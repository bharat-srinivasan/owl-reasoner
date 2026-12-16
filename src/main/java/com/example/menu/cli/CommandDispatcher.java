package com.example.menu.cli;

import java.util.Arrays;
import java.util.Map;

/**
 * Resolves a command name without knowing how that command is implemented.
 */
public final class CommandDispatcher {
  private final Map<String, Command> commands;

  public CommandDispatcher(Map<String, Command> commands) {
    this.commands = Map.copyOf(commands);
  }

  public void run(String[] arguments) throws Exception {
    String name = arguments.length == 0 ? "demo" : arguments[0];
    Command command = commands.get(name);
    if (command == null) {
      throw new IllegalArgumentException("Unknown arguments; use --help");
    }
    command.execute(arguments.length == 0 ? new String[0]
        : Arrays.copyOfRange(arguments, 1, arguments.length));
  }
}
