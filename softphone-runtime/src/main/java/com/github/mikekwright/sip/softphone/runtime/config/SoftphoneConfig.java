package com.github.mikekwright.sip.softphone.runtime.config;

import com.github.mikekwright.sip.softphone.core.transcript.ListenOptions;
import com.github.mikekwright.sip.softphone.runtime.media.AudioCodec;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** The complete, validated configuration of one softphone process (spec 016). */
public record SoftphoneConfig(Profile profile, Sip sip, Media media, Speech speech, Calls calls,
                              Diagnostics diagnostics) {

    public SoftphoneConfig {
        Objects.requireNonNull(profile, "profile");
        Objects.requireNonNull(sip, "sip");
        Objects.requireNonNull(media, "media");
        Objects.requireNonNull(speech, "speech");
        Objects.requireNonNull(calls, "calls");
        Objects.requireNonNull(diagnostics, "diagnostics");
    }

    public enum Transport {
        UDP, TCP, TLS;

        public String jain() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /**
     * SIP account and signalling.
     *
     * @param localAddress  address to bind and advertise in Via and Contact
     * @param localPort     SIP port to bind; 0 picks a free one
     * @param user          account user part, as in {@code sip:user@domain}
     * @param domain        account domain (and default registrar)
     * @param authUser      digest user name when it differs from {@code user}
     * @param registrar     registrar URI host[:port]; defaults to the domain
     * @param outboundProxy host[:port] every request is sent through, if any
     */
    public record Sip(String localAddress, int localPort, Transport transport, String user, String domain,
                      Optional<String> displayName, Optional<String> authUser, Optional<Secret> password,
                      boolean register, Optional<String> registrar, Optional<String> outboundProxy,
                      Duration registerExpires, String userAgent) {
        public String effectiveAuthUser() {
            return authUser.orElse(user);
        }

        public String effectiveRegistrar() {
            return registrar.orElse(domain);
        }

        public String aor() {
            return "sip:" + user + "@" + domain;
        }
    }

    /** RTP media. {@code publicAddress} is advertised in SDP instead of the bind address (static NAT). */
    public record Media(int rtpPortMin, int rtpPortMax, List<AudioCodec> codecs, Optional<String> publicAddress) {
        public Media {
            codecs = List.copyOf(codecs);
        }
    }

    public enum SttProvider { NONE, FAKE, OPENAI }

    public enum TtsProvider { TONE, FAKE, OPENAI }

    /**
     * Speech backends (specs 006 and 007). The OpenAI provider speaks the OpenAI audio API, which
     * self-hosted servers such as whisper.cpp's server or Speaches also implement.
     */
    public record Speech(SttProvider stt, URI sttUrl, String sttModel, Optional<String> sttLanguage,
                         Optional<Secret> sttApiKey, TtsProvider tts, URI ttsUrl, String ttsModel, String ttsVoice,
                         Optional<Secret> ttsApiKey) {
    }

    /** Call defaults and safety limits. {@code maxCallDuration} hangs up calls an automated client forgot. */
    public record Calls(Duration ringTimeout, Duration maxCallDuration, ListenOptions listen) {
    }

    /** Diagnostics (spec 015). {@code sipTrace} logs every SIP message with auth headers redacted. */
    public record Diagnostics(boolean sipTrace) {
    }
}
