package com.example.menu;

import com.example.menu.application.DemoService;
import com.example.menu.application.ScenarioRunner;
import com.example.menu.cli.Command;
import com.example.menu.cli.CommandDispatcher;
import com.example.menu.cli.DemoCommand;
import com.example.menu.cli.ExplainCommand;
import com.example.menu.cli.QueryCommand;
import com.example.menu.knowledge.SparqlQueryService;
import com.example.menu.reporting.ConsoleReporter;
import com.example.menu.reporting.ReportRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.PrintStream;
import java.nio.file.Path;
import java.util.Map;

/**
 * Composition root: wires dependencies and starts the CLI.
 */
public final class OwlReasoner {
  private OwlReasoner() {
  }

  public static void main(String[] args) throws Exception {
    application(System.out).run(args);
  }

  static CommandDispatcher application(PrintStream output) {
    ConsoleReporter console = new ConsoleReporter(output);
    SparqlQueryService queries = new SparqlQueryService();
    ReportRepository reports = new ReportRepository(new ObjectMapper(), queries, Path.of("queries"));
    ScenarioRunner runner = new ScenarioRunner(Path.of("ontology/food-ontology.owl"));
    DemoService demo = new DemoService(runner, reports, console);
    Command help = arguments -> console.help();
    return new CommandDispatcher(Map.of(
        "demo", new DemoCommand(demo),
        "explain", new ExplainCommand(reports, console),
        "query", new QueryCommand(reports, queries, output),
        "help", help,
        "--help", help));
  }
}
