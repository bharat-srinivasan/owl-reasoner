package com.example.menu.cli;

/**
 * A CLI operation. Arguments exclude the command name.
 */
@FunctionalInterface
public interface Command {
  void execute(String[] arguments) throws Exception;
}
