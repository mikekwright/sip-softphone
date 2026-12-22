package com.github.mikekwright.sip.softphone.tui;

import com.github.mikekwright.sip.softphone.core.Softphone;
import com.github.mikekwright.sip.softphone.runtime.config.ConfigException;
import com.github.mikekwright.sip.softphone.runtime.config.ConfigLoader;
import com.github.mikekwright.sip.softphone.runtime.config.SoftphoneConfig;
import com.github.mikekwright.sip.softphone.testkit.Softphones;
import org.jline.reader.EndOfFileException;
import org.jline.reader.LineReader;
import org.jline.reader.LineReaderBuilder;
import org.jline.reader.UserInterruptException;
import org.jline.reader.impl.completer.StringsCompleter;
import org.jline.terminal.Terminal;
import org.jline.terminal.TerminalBuilder;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/**
 * {@code softphone-tui [--profile loopback|dev|prod] [--config file] [--set key=value ...]}
 *
 * <p>A line-oriented terminal client over the shared API (spec 012). Call events print above the
 * prompt while you type. Ctrl-D or {@code quit} hangs up and exits.
 */
public final class TuiMain {
    private TuiMain() {
    }

    public static void main(String[] argv) throws IOException {
        List<String> args = Arrays.asList(argv);
        if (args.contains("--help") || args.contains("-h")) {
            System.out.println("""
                    usage: softphone-tui [--profile loopback|dev|prod] [--config FILE] [--set KEY=VALUE]...
                      --profile loopback   calls go to a built-in echo line; nothing leaves the machine
                    Run with --help-config to list every setting. Type 'help' at the prompt for commands.""");
            return;
        }
        if (args.contains("--help-config")) {
            System.out.println(ConfigLoader.describeKeys());
            return;
        }
        SoftphoneConfig config;
        try {
            config = ConfigLoader.load(args, System.getenv());
        } catch (ConfigException e) {
            System.err.println("softphone-tui: invalid configuration");
            e.problems().forEach(p -> System.err.println("  - " + p));
            System.exit(2);
            return;
        }
        try (Terminal terminal = TerminalBuilder.builder().system(true).build();
             Softphone phone = Softphones.open(config)) {
            LineReader reader = LineReaderBuilder.builder().terminal(terminal).appName("softphone")
                    .completer(new StringsCompleter(Commands.NAMES)).build();
            Console console = new Console() {
                @Override
                public void println(String line) {
                    terminal.writer().println(line);
                    terminal.flush();
                }

                @Override
                public void event(String line) {
                    reader.printAbove(line);
                }
            };
            try (Commands commands = new Commands(phone, console)) {
                console.println("Softphone ready (" + config.profile().key() + " profile, " + config.sip().aor()
                        + "). Type 'help' for commands.");
                boolean running = true;
                while (running) {
                    String line;
                    try {
                        line = reader.readLine(commands.prompt());
                    } catch (UserInterruptException e) {
                        console.println("Type 'quit' to hang up and exit.");
                        continue;
                    } catch (EndOfFileException e) {
                        break;
                    }
                    running = commands.execute(line);
                }
                console.println("Hanging up and exiting.");
            }
        }
    }
}
