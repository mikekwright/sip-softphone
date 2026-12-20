package com.github.mikekwright.sip.softphone.runtime.config;

import com.github.mikekwright.sip.softphone.core.transcript.ListenOptions;
import com.github.mikekwright.sip.softphone.runtime.media.AudioCodec;

import java.io.IOException;
import java.io.Reader;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;

/**
 * Loads {@link SoftphoneConfig} (spec 016).
 *
 * <p>Precedence, lowest first: profile defaults, the properties file ({@code --config <path>} or
 * {@code SOFTPHONE_CONFIG}), environment variables ({@code SOFTPHONE_SIP_PASSWORD} for
 * {@code sip.password}: upper case, dots and dashes become underscores), then
 * {@code --set key=value} arguments. Unknown keys are errors so typos fail fast. Every problem is
 * reported at once.
 */
public final class ConfigLoader {
    public static final String ENV_PREFIX = "SOFTPHONE_";

    /** Every supported key with its description, for validation and {@code --help-config}. */
    public static final Map<String, String> KEYS = keys();

    private ConfigLoader() {
    }

    /** Parses {@code --config}, {@code --profile} and {@code --set} from {@code args} and loads. */
    public static SoftphoneConfig load(List<String> args, Map<String, String> environment) {
        Map<String, String> overrides = new LinkedHashMap<>();
        Optional<Path> file = Optional.ofNullable(environment.get(ENV_PREFIX + "CONFIG")).map(Path::of);
        List<String> problems = new ArrayList<>();
        for (int i = 0; i < args.size(); i++) {
            String a = args.get(i);
            String next = i + 1 < args.size() ? args.get(i + 1) : null;
            switch (a) {
                case "--config" -> {
                    if (next == null) {
                        problems.add("--config needs a path");
                    } else {
                        file = Optional.of(Path.of(next));
                        i++;
                    }
                }
                case "--profile" -> {
                    if (next == null) {
                        problems.add("--profile needs a value");
                    } else {
                        overrides.put("profile", next);
                        i++;
                    }
                }
                case "--set" -> {
                    if (next == null || !next.contains("=")) {
                        problems.add("--set needs key=value");
                    } else {
                        overrides.put(next.substring(0, next.indexOf('=')).trim(), next.substring(next.indexOf('=') + 1));
                        i++;
                    }
                }
                default -> problems.add("unknown argument: " + a);
            }
        }
        if (!problems.isEmpty()) {
            throw new ConfigException(problems);
        }
        Map<String, String> fromFile = file.map(ConfigLoader::readFile).orElse(Map.of());
        return resolve(fromFile, fromEnvironment(environment), overrides);
    }

    /** Merges the three sources and validates. */
    public static SoftphoneConfig resolve(Map<String, String> fromFile, Map<String, String> fromEnvironment,
                                          Map<String, String> overrides) {
        Map<String, String> merged = new TreeMap<>();
        merged.putAll(fromFile);
        merged.putAll(fromEnvironment);
        merged.putAll(overrides);
        return new Reader2(merged, fromFile.keySet(), fromEnvironment, overrides).build();
    }

    static Map<String, String> readFile(Path path) {
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            p.load(r);
        } catch (IOException e) {
            throw new ConfigException(List.of("cannot read config file " + path + ": " + e.getMessage()));
        }
        Map<String, String> out = new TreeMap<>();
        p.stringPropertyNames().forEach(k -> out.put(k, p.getProperty(k).trim()));
        return out;
    }

    static Map<String, String> fromEnvironment(Map<String, String> environment) {
        Map<String, String> out = new TreeMap<>();
        for (String key : KEYS.keySet()) {
            String value = environment.get(envName(key));
            if (value != null) {
                out.put(key, value);
            }
        }
        return out;
    }

    public static String envName(String key) {
        return ENV_PREFIX + key.toUpperCase(Locale.ROOT).replace('.', '_').replace('-', '_');
    }

    /** One-line-per-key help text. */
    public static String describeKeys() {
        StringBuilder b = new StringBuilder();
        KEYS.forEach((k, v) -> b.append(String.format("  %-26s %s (env %s)%n", k, v, envName(k))));
        return b.toString();
    }

    private static Map<String, String> keys() {
        Map<String, String> k = new LinkedHashMap<>();
        k.put("profile", "loopback, dev or prod (default loopback)");
        k.put("sip.local.address", "address to bind and advertise (default: first site-local IPv4, 127.0.0.1 for loopback)");
        k.put("sip.local.port", "SIP port, 0 for any free port (default 5060, loopback 0)");
        k.put("sip.transport", "udp or tcp (default udp)");
        k.put("sip.user", "account user part (required for dev and prod)");
        k.put("sip.domain", "account domain (required for dev and prod)");
        k.put("sip.display-name", "display name in From");
        k.put("sip.auth-user", "digest user name if different from sip.user");
        k.put("sip.password", "digest password; in prod only from the environment or --set");
        k.put("sip.password-file", "file whose first line is the digest password");
        k.put("sip.register", "true to REGISTER with the registrar (default true for dev and prod)");
        k.put("sip.registrar", "registrar host[:port] (default sip.domain)");
        k.put("sip.outbound-proxy", "host[:port] to send every request through");
        k.put("sip.register.expires", "registration lifetime in seconds (default 600)");
        k.put("media.rtp.port-min", "lowest RTP port (default 16384)");
        k.put("media.rtp.port-max", "highest RTP port (default 16483)");
        k.put("media.codecs", "comma separated codec preference, PCMU and PCMA (default PCMU,PCMA)");
        k.put("media.public-address", "address to advertise in SDP when behind static NAT");
        k.put("speech.stt", "none, fake or openai (default fake for loopback, none otherwise)");
        k.put("speech.stt.url", "OpenAI-compatible base URL (default https://api.openai.com/v1)");
        k.put("speech.stt.model", "transcription model (default whisper-1)");
        k.put("speech.stt.language", "ISO-639-1 language hint, e.g. en");
        k.put("speech.stt.api-key", "API key for the transcription service");
        k.put("speech.tts", "tone, fake or openai (default fake for loopback, tone otherwise)");
        k.put("speech.tts.url", "OpenAI-compatible base URL (default https://api.openai.com/v1)");
        k.put("speech.tts.model", "speech model (default gpt-4o-mini-tts)");
        k.put("speech.tts.voice", "voice name (default alloy)");
        k.put("speech.tts.api-key", "API key for the speech service");
        k.put("calls.ring-timeout", "seconds to wait for an answer (default 60)");
        k.put("calls.max-duration", "seconds after which a call is hung up automatically (default 1800)");
        k.put("listen.silence", "seconds of silence that end a listen (default 3)");
        k.put("listen.no-speech-timeout", "seconds to wait for speech to start (default 15)");
        k.put("listen.max-duration", "maximum seconds for one listen (default 120)");
        k.put("diagnostics.sip-trace", "true to log every SIP message, auth headers redacted");
        return Collections.unmodifiableMap(k);
    }

    /** Reads and validates the merged map. */
    private static final class Reader2 {
        private final Map<String, String> values;
        private final Set<String> fileKeys;
        private final Map<String, String> environment;
        private final Map<String, String> overrides;
        private final List<String> problems = new ArrayList<>();

        Reader2(Map<String, String> values, Set<String> fileKeys, Map<String, String> environment,
                Map<String, String> overrides) {
            this.values = values;
            this.fileKeys = fileKeys;
            this.environment = environment;
            this.overrides = overrides;
        }

        SoftphoneConfig build() {
            for (String key : values.keySet()) {
                if (!KEYS.containsKey(key)) {
                    problems.add("unknown key '" + key + "'");
                }
            }
            Profile profile = Profile.LOOPBACK;
            try {
                profile = Profile.parse(values.getOrDefault("profile", "loopback"));
            } catch (IllegalArgumentException e) {
                problems.add(e.getMessage());
            }
            boolean loopback = profile == Profile.LOOPBACK;

            String address = values.getOrDefault("sip.local.address", loopback ? "127.0.0.1" : defaultAddress());
            int port = integer("sip.local.port", loopback ? 0 : 5060, 0, 65535);
            SoftphoneConfig.Transport transport = SoftphoneConfig.Transport.UDP;
            String t = values.getOrDefault("sip.transport", "udp");
            try {
                transport = SoftphoneConfig.Transport.valueOf(t.toUpperCase(Locale.ROOT));
                if (transport == SoftphoneConfig.Transport.TLS) {
                    problems.add("sip.transport tls is not supported yet (WD-SIP-37); use udp or tcp");
                }
            } catch (IllegalArgumentException e) {
                problems.add("sip.transport must be udp or tcp, not '" + t + "'");
            }
            String user = values.getOrDefault("sip.user", loopback ? "softphone" : null);
            String domain = values.getOrDefault("sip.domain", loopback ? "loopback.invalid" : null);
            if (user == null || user.isBlank()) {
                problems.add("sip.user is required for the " + profile.key() + " profile");
            }
            if (domain == null || domain.isBlank()) {
                problems.add("sip.domain is required for the " + profile.key() + " profile");
            }
            Optional<Secret> password = password(profile);
            boolean register = bool("sip.register", !loopback);
            if (register && password.isEmpty()) {
                problems.add("sip.register is true but no password is set (SOFTPHONE_SIP_PASSWORD or sip.password-file)");
            }
            Duration expires = Duration.ofSeconds(integer("sip.register.expires", 600, 60, 86400));

            int rtpMin = integer("media.rtp.port-min", 16384, 1024, 65534);
            int rtpMax = integer("media.rtp.port-max", 16483, 1025, 65535);
            if (rtpMax <= rtpMin) {
                problems.add("media.rtp.port-max must be greater than media.rtp.port-min");
            }
            List<AudioCodec> codecs = new ArrayList<>();
            for (String c : values.getOrDefault("media.codecs", "PCMU,PCMA").split(",")) {
                try {
                    codecs.add(AudioCodec.valueOf(c.trim().toUpperCase(Locale.ROOT)));
                } catch (IllegalArgumentException e) {
                    problems.add("media.codecs: unsupported codec '" + c.trim() + "' (PCMU, PCMA)");
                }
            }

            SoftphoneConfig.SttProvider stt = enumValue("speech.stt", SoftphoneConfig.SttProvider.class,
                    loopback ? SoftphoneConfig.SttProvider.FAKE : SoftphoneConfig.SttProvider.NONE);
            SoftphoneConfig.TtsProvider tts = enumValue("speech.tts", SoftphoneConfig.TtsProvider.class,
                    loopback ? SoftphoneConfig.TtsProvider.FAKE : SoftphoneConfig.TtsProvider.TONE);
            URI sttUrl = uri("speech.stt.url", "https://api.openai.com/v1");
            URI ttsUrl = uri("speech.tts.url", "https://api.openai.com/v1");
            Optional<Secret> sttKey = secret("speech.stt.api-key", profile);
            Optional<Secret> ttsKey = secret("speech.tts.api-key", profile);

            Duration ring = Duration.ofSeconds(integer("calls.ring-timeout", 60, 1, 600));
            Duration maxCall = Duration.ofSeconds(integer("calls.max-duration", 1800, 10, 86400));
            ListenOptions listen = ListenOptions.defaults();
            try {
                listen = new ListenOptions(seconds("listen.silence", 3.0), seconds("listen.no-speech-timeout", 15.0),
                        seconds("listen.max-duration", 120.0));
            } catch (IllegalArgumentException e) {
                problems.add("listen: " + e.getMessage());
            }
            boolean trace = bool("diagnostics.sip-trace", profile == Profile.DEV);

            if (!problems.isEmpty()) {
                throw new ConfigException(problems);
            }
            return new SoftphoneConfig(profile,
                    new SoftphoneConfig.Sip(address, port, transport, user, domain, opt("sip.display-name"),
                            opt("sip.auth-user"), password, register, opt("sip.registrar"), opt("sip.outbound-proxy"),
                            expires, "sip-softphone/0.1"),
                    new SoftphoneConfig.Media(rtpMin, rtpMax, codecs, opt("media.public-address")),
                    new SoftphoneConfig.Speech(stt, sttUrl, values.getOrDefault("speech.stt.model", "whisper-1"),
                            opt("speech.stt.language"), sttKey, tts, ttsUrl,
                            values.getOrDefault("speech.tts.model", "gpt-4o-mini-tts"),
                            values.getOrDefault("speech.tts.voice", "alloy"), ttsKey),
                    new SoftphoneConfig.Calls(ring, maxCall, listen),
                    new SoftphoneConfig.Diagnostics(trace));
        }

        private Optional<Secret> password(Profile profile) {
            Optional<Secret> direct = secret("sip.password", profile);
            Optional<String> file = opt("sip.password-file");
            if (direct.isPresent() && file.isPresent()) {
                problems.add("set only one of sip.password and sip.password-file");
            }
            if (file.isPresent()) {
                try {
                    String first = Files.readAllLines(Path.of(file.get()), StandardCharsets.UTF_8).stream()
                            .findFirst().orElse("").strip();
                    if (first.isEmpty()) {
                        problems.add("sip.password-file " + file.get() + " is empty");
                        return Optional.empty();
                    }
                    return Optional.of(Secret.of(first));
                } catch (IOException e) {
                    problems.add("cannot read sip.password-file " + file.get() + ": " + e.getMessage());
                    return Optional.empty();
                }
            }
            return direct;
        }

        private Optional<Secret> secret(String key, Profile profile) {
            Optional<String> v = opt(key);
            if (v.isPresent() && profile == Profile.PROD && fileKeys.contains(key)
                    && !environment.containsKey(key) && !overrides.containsKey(key)) {
                problems.add(key + " must not be stored in the config file in the prod profile; use "
                        + envName(key) + (key.equals("sip.password") ? " or sip.password-file" : ""));
            }
            return v.map(Secret::of);
        }

        private Optional<String> opt(String key) {
            String v = values.get(key);
            return v == null || v.isBlank() ? Optional.empty() : Optional.of(v.trim());
        }

        private int integer(String key, int def, int min, int max) {
            String v = values.get(key);
            if (v == null) {
                return def;
            }
            try {
                int i = Integer.parseInt(v.trim());
                if (i < min || i > max) {
                    problems.add(key + " must be between " + min + " and " + max + ", not " + i);
                    return def;
                }
                return i;
            } catch (NumberFormatException e) {
                problems.add(key + " must be a whole number, not '" + v + "'");
                return def;
            }
        }

        private Duration seconds(String key, double def) {
            String v = values.get(key);
            double d = def;
            if (v != null) {
                try {
                    d = Double.parseDouble(v.trim());
                } catch (NumberFormatException e) {
                    problems.add(key + " must be a number of seconds, not '" + v + "'");
                }
            }
            return Duration.ofMillis(Math.round(d * 1000));
        }

        private boolean bool(String key, boolean def) {
            String v = values.get(key);
            if (v == null) {
                return def;
            }
            return switch (v.trim().toLowerCase(Locale.ROOT)) {
                case "true", "yes", "1", "on" -> true;
                case "false", "no", "0", "off" -> false;
                default -> {
                    problems.add(key + " must be true or false, not '" + v + "'");
                    yield def;
                }
            };
        }

        private <E extends Enum<E>> E enumValue(String key, Class<E> type, E def) {
            String v = values.get(key);
            if (v == null) {
                return def;
            }
            try {
                return Enum.valueOf(type, v.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                problems.add(key + ": unknown value '" + v + "'");
                return def;
            }
        }

        private URI uri(String key, String def) {
            String v = values.getOrDefault(key, def);
            try {
                URI u = URI.create(v.endsWith("/") ? v.substring(0, v.length() - 1) : v);
                if (u.getScheme() == null || !(u.getScheme().equals("http") || u.getScheme().equals("https"))) {
                    problems.add(key + " must be an http or https URL");
                }
                return u;
            } catch (IllegalArgumentException e) {
                problems.add(key + " is not a valid URL: " + v);
                return URI.create(def);
            }
        }
    }

    /** First site-local IPv4 address, else the loopback address. */
    static String defaultAddress() {
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) {
                    continue;
                }
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) {
                        return a.getHostAddress();
                    }
                }
            }
        } catch (SocketException e) {
            // fall through
        }
        return "127.0.0.1";
    }
}
