package com.example.menu.reporting;

import com.example.menu.application.ScenarioResult;
import com.example.menu.model.Decision;

import java.io.PrintStream;
import java.nio.file.Path;
import java.util.StringJoiner;

/**
 * Human-readable output; does not read files or invoke the reasoner.
 */
public final class ConsoleReporter {
  private final PrintStream output;

  public ConsoleReporter(PrintStream output) {
    this.output = output;
  }

  public void help() {
    output.println("Commands (run from project root):\n"
        + "  demo [input.json] [output-dir]  Original menu and all substitutions\n"
        + "  explain recipe-id guest-id [scenario-dir]  Read a generated explanation\n"
        + "  query query.rq [scenario-dir]  SELECT over exported facts\n"
        + "Defaults: data/menu_data.json, output; ontology/food-ontology.owl");
  }

  public void scenario(ScenarioResult result) {
    output.println("\nSCENARIO: " + result.scenario() + " " + result.replacements()
        + " | OWL 2 DL valid; consistent");
    output.printf("%-20s %-8s %-12s %s%n", "Recipe", "Guest", "Outcome", "Requirements");
    for (Decision decision : result.decisions()) {
      StringJoiner detail = new StringJoiner(", ");
      decision.requirements().forEach((requirement, assessment) ->
          detail.add(requirement + "=" + assessment.outcome()));
      output.printf("%-20s %-8s %-12s %s%n", decision.recipe(), decision.guest(),
          decision.outcome(), detail);
    }
  }

  public void explanation(Decision decision) {
    output.println(decision.scenario() + ": " + decision.recipe() + " / " + decision.guest()
        + " = " + decision.outcome());
    decision.requirements().forEach((requirement, assessment) -> {
      output.println("\n" + requirement + " = " + assessment.outcome());
      assessment.evidence().forEach(e -> output.println("  " + e));
      assessment.caveats().forEach(e -> output.println("  " + e));
    });
  }

  public void completed(Path directory) {
    output.println("\nRDF, query results, and explanations written to " + directory.toAbsolutePath());
  }
}
