package com.github.mikekwright.sip.softphone.runtime;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** Spec 004 and 013 boundaries, checked on the sources of every production module. */
class ArchitectureTest {
    private static final Path ROOT = Path.of("..").toAbsolutePath().normalize();
    private static final String JAIN_PACKAGE = "com/github/mikekwright/sip/softphone/runtime/sip/jain/";

    private static List<Path> sources(String module) throws IOException {
        Path dir = ROOT.resolve(module).resolve("src/main/java");
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> s = Files.walk(dir)) {
            return s.filter(p -> p.toString().endsWith(".java")).toList();
        }
    }

    @Test
    void noJainSipTypeLeavesTheAdapterPackage() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (String module : List.of("softphone-core", "softphone-runtime", "softphone-mcp", "sample-client")) {
            for (Path p : sources(module)) {
                if (p.toString().replace('\\', '/').contains(JAIN_PACKAGE)) {
                    continue;
                }
                String text = Files.readString(p);
                if (text.contains("import javax.sip") || text.contains("import gov.nist")
                        || text.contains("import javax.sdp")) {
                    offenders.add(ROOT.relativize(p).toString());
                }
            }
        }
        assertThat(offenders).as("files importing JAIN SIP outside runtime.sip.jain").isEmpty();
    }

    @Test
    void coreHasNoTransportOrFrontEndTypes() throws IOException {
        for (Path p : sources("softphone-core")) {
            String text = Files.readString(p);
            assertThat(text).as(p.toString()).doesNotContain("import io.netty").doesNotContain("import com.fasterxml")
                    .doesNotContain("import org.jline").doesNotContain(".runtime.").doesNotContain(".mcp.")
                    .doesNotContain(".tui.");
        }
    }

    @Test
    void frontEndsDoNotReachIntoSipOrMedia() throws IOException {
        for (String module : List.of("softphone-mcp", "sample-client")) {
            for (Path p : sources(module)) {
                String text = Files.readString(p);
                assertThat(text).as(p.toString()).doesNotContain(".runtime.sip").doesNotContain(".runtime.media")
                        .doesNotContain("import io.netty");
            }
        }
    }

    @Test
    void noKotlinOrScalaRemains() throws IOException {
        try (Stream<Path> s = Files.walk(ROOT)) {
            List<Path> legacy = s.filter(p -> !p.toString().contains("/build/") && !p.toString().contains("/.gradle/"))
                    .filter(p -> p.toString().endsWith(".kt") || p.toString().endsWith(".scala")).toList();
            assertThat(legacy).isEmpty();
        }
    }
}
