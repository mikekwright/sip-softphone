package com.github.mikekwright.sip.softphone.runtime.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** WD-SIP-24: precedence, validation and secret handling. */
class ConfigLoaderTest {

    @Test
    void loopbackNeedsNothing() {
        SoftphoneConfig c = ConfigLoader.load(List.of(), Map.of());
        assertThat(c.profile()).isEqualTo(Profile.LOOPBACK);
        assertThat(c.sip().register()).isFalse();
        assertThat(c.speech().stt()).isEqualTo(SoftphoneConfig.SttProvider.FAKE);
        assertThat(c.calls().listen().silence()).isEqualTo(Duration.ofSeconds(3));
    }

    @Test
    void precedenceIsFileThenEnvironmentThenArguments(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("softphone.properties");
        Files.writeString(file, "profile=dev\nsip.user=fromfile\nsip.domain=file.test\nsip.register=false\n"
                + "listen.silence=2\n");
        SoftphoneConfig c = ConfigLoader.load(List.of("--config", file.toString(), "--set", "sip.domain=args.test"),
                Map.of("SOFTPHONE_SIP_USER", "fromenv", "SOFTPHONE_SIP_DOMAIN", "env.test"));
        assertThat(c.sip().user()).isEqualTo("fromenv");
        assertThat(c.sip().domain()).isEqualTo("args.test");
        assertThat(c.calls().listen().silence()).isEqualTo(Duration.ofSeconds(2));
        assertThat(c.diagnostics().sipTrace()).isTrue();
    }

    @Test
    void everyProblemIsReportedAtOnce() {
        assertThatThrownBy(() -> ConfigLoader.resolve(Map.of(), Map.of(), Map.of("profile", "prod",
                "sip.local.port", "99999", "media.codecs", "PCMU,OPUS", "sip.transprt", "udp")))
                .isInstanceOf(ConfigException.class)
                .satisfies(e -> assertThat(((ConfigException) e).problems()).hasSizeGreaterThanOrEqualTo(5))
                .hasMessageContaining("sip.user is required")
                .hasMessageContaining("sip.local.port must be between")
                .hasMessageContaining("unsupported codec 'OPUS'")
                .hasMessageContaining("unknown key 'sip.transprt'")
                .hasMessageContaining("no password is set");
    }

    @Test
    void prodRefusesSecretsInTheConfigFile() {
        Map<String, String> file = Map.of("profile", "prod", "sip.user", "a", "sip.domain", "d", "sip.password", "x");
        assertThatThrownBy(() -> ConfigLoader.resolve(file, Map.of(), Map.of()))
                .hasMessageContaining("must not be stored in the config file");
        SoftphoneConfig ok = ConfigLoader.resolve(Map.of("profile", "prod", "sip.user", "a", "sip.domain", "d"),
                ConfigLoader.fromEnvironment(Map.of("SOFTPHONE_SIP_PASSWORD", "x")), Map.of());
        assertThat(ok.sip().password()).contains(Secret.of("x"));
    }

    @Test
    void passwordFile(@TempDir Path dir) throws Exception {
        Path pw = dir.resolve("pw");
        Files.writeString(pw, "hunter2\n");
        SoftphoneConfig c = ConfigLoader.resolve(Map.of("profile", "prod", "sip.user", "a", "sip.domain", "d",
                "sip.password-file", pw.toString()), Map.of(), Map.of());
        assertThat(c.sip().password().orElseThrow().reveal()).isEqualTo("hunter2");
    }

    @Test
    void secretsNeverPrint() {
        SoftphoneConfig c = ConfigLoader.resolve(Map.of(), Map.of(), Map.of("profile", "dev", "sip.user", "a",
                "sip.domain", "d", "sip.password", "hunter2", "speech.stt.api-key", "sk-live"));
        assertThat(c.toString()).doesNotContain("hunter2").doesNotContain("sk-live").contains("********");
    }

    @Test
    void environmentNames() {
        assertThat(ConfigLoader.envName("sip.password-file")).isEqualTo("SOFTPHONE_SIP_PASSWORD_FILE");
        assertThat(ConfigLoader.describeKeys()).contains("SOFTPHONE_LISTEN_SILENCE");
    }
}
