package com.example.menu.cli;

import com.example.menu.model.Decision;
import com.example.menu.reporting.ConsoleReporter;
import com.example.menu.reporting.ReportRepository;

import java.nio.file.Path;

public final class ExplainCommand implements Command {
  private final ReportRepository reports;
  private final ConsoleReporter console;

  public ExplainCommand(ReportRepository reports, ConsoleReporter console) {
    this.reports = reports;
    this.console = console;
  }

  @Override
  public void execute(String[] arguments) throws Exception {
    if (arguments.length < 2 || arguments.length > 3) {
      throw new IllegalArgumentException("explain requires recipe and guest IDs, plus optional scenario directory");
    }
    Path directory = Path.of(arguments.length > 2 ? arguments[2] : "output");
    for (Decision decision : reports.readDecisions(directory)) {
      if (decision.recipe().equals(arguments[0]) && decision.guest().equals(arguments[1])) {
        console.explanation(decision);
        return;
      }
    }
    throw new IllegalArgumentException("No generated result for recipe/guest " + arguments[0] + "/" + arguments[1]);
  }
}
