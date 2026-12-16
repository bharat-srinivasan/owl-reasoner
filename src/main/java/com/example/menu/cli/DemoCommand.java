package com.example.menu.cli;

import com.example.menu.application.DemoService;

import java.nio.file.Path;

public final class DemoCommand implements Command {
  private final DemoService demo;

  public DemoCommand(DemoService demo) {
    this.demo = demo;
  }

  @Override
  public void execute(String[] arguments) throws Exception {
    if (arguments.length > 2) {
      throw new IllegalArgumentException("Unknown arguments; use --help");
    }
    Path input = Path.of(arguments.length > 0 ? arguments[0] : "data/menu_data.json");
    Path output = Path.of(arguments.length > 1 ? arguments[1] : "output");
    demo.run(input, output);
  }
}
