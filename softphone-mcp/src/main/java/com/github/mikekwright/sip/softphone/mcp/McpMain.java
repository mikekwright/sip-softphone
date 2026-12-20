package com.github.mikekwright.sip.softphone.mcp;

import com.github.mikekwright.sip.softphone.core.Softphone;
import com.github.mikekwright.sip.softphone.runtime.config.ConfigException;
import com.github.mikekwright.sip.softphone.runtime.config.ConfigLoader;
import com.github.mikekwright.sip.softphone.runtime.config.SoftphoneConfig;
import com.github.mikekwright.sip.softphone.testkit.Softphones;

import java.io.FileOutputStream;
import java.io.FileDescriptor;
import java.io.OutputStream;
import java.io.PrintStream;
import java.util.Arrays;
import java.util.List;

/**
 * {@code softphone-mcp [--profile loopback|dev|prod] [--config file] [--set key=value ...]}
 *
 * <p>Starts the softphone and serves MCP on stdin and stdout until stdin closes. Exit codes:
 * 0 after a clean shutdown, 2 for bad configuration, 1 for anything else.
 */
public final class McpMain {
    private McpMain() {
    }

    public static void main(String[] argv) {
        // stdout carries the protocol and nothing else: keep a handle to it, then point System.out
        // at stderr so a stray print from any library cannot corrupt the stream.
        OutputStream protocolOut = new FileOutputStream(FileDescriptor.out);
        System.setOut(new PrintStream(new FileOutputStream(FileDescriptor.err), true));

        List<String> args = Arrays.asList(argv);
        if (args.contains("--help") || args.contains("-h")) {
            System.err.println(usage());
            return;
        }
        if (args.contains("--help-config")) {
            System.err.println(ConfigLoader.describeKeys());
            return;
        }
        SoftphoneConfig config;
        try {
            config = ConfigLoader.load(args, System.getenv());
        } catch (ConfigException e) {
            System.err.println("softphone-mcp: invalid configuration");
            e.problems().forEach(p -> System.err.println("  - " + p));
            System.err.println("Run with --help-config to list every setting.");
            System.exit(2);
            return;
        }
        int code = 0;
        try (Softphone phone = Softphones.open(config)) {
            new McpServer(System.in, protocolOut, phone).run();
        } catch (Exception e) {
            System.err.println("softphone-mcp: " + e);
            code = 1;
        }
        System.exit(code);
    }

    static String usage() {
        return """
                usage: softphone-mcp [--profile loopback|dev|prod] [--config FILE] [--set KEY=VALUE]...

                Serves the Model Context Protocol on stdin/stdout. Logs go to stderr.
                  --profile loopback   calls go to a built-in echo line; nothing leaves the machine
                  --config FILE        properties file; SOFTPHONE_CONFIG works too
                  --set KEY=VALUE      override one setting (see --help-config)
                Settings can also come from SOFTPHONE_* environment variables.""";
    }
}
