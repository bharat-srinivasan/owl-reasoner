package com.example.menu.application;

import com.example.menu.ingestion.MenuData;
import com.example.menu.knowledge.RdfMapper;
import com.example.menu.model.Decision;
import com.example.menu.reporting.ConsoleReporter;
import com.example.menu.reporting.ReportRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.apache.jena.rdf.model.Model;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Coordinates the original menu and independent substitutions.
 */
public final class DemoService {
  private final ScenarioRunner runner;
  private final ReportRepository reports;
  private final ConsoleReporter console;

  public DemoService(ScenarioRunner runner, ReportRepository reports, ConsoleReporter console) {
    this.runner = runner;
    this.reports = reports;
    this.console = console;
  }

  public void run(Path input, Path output) throws Exception {
    MenuData data = new MenuData(input);
    Model asserted = new RdfMapper().map(data);
    try {
      List<Decision> all = new ArrayList<>();
      all.addAll(runScenario(data, asserted, "original", Map.of(), output));
      for (JsonNode substitution : data.rows("substitutions")) {
        String id = substitution.get("id").asText();
        String directory = URLEncoder.encode(id, StandardCharsets.UTF_8).replace(".", "%2E");
        Map<String, String> replacements = Map.of(substitution.get("source_product_id").asText(),
            substitution.get("replacement_product_id").asText());
        all.addAll(runScenario(data, asserted, id, replacements,
            output.resolve("scenarios").resolve(directory)));
      }
      reports.writeAllDecisions(output, all);
      console.completed(output);
    } finally {
      asserted.close();
    }
  }

  private List<Decision> runScenario(MenuData data, Model asserted, String scenario,
                                     Map<String, String> replacements, Path output) throws Exception {
    try (ScenarioResult result = runner.run(data, asserted, scenario, replacements)) {
      reports.writeScenario(output, asserted, result);
      console.scenario(result);
      return result.decisions();
    }
  }
}
