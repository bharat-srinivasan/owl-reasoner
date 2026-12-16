package com.example.menu.application;

import com.example.menu.decision.DecisionEngine;
import com.example.menu.evidence.EvidenceResolver;
import com.example.menu.ingestion.MenuData;
import com.example.menu.knowledge.HermitReasonerService;
import com.example.menu.model.Decision.Assessment;
import com.fasterxml.jackson.databind.JsonNode;
import org.apache.jena.rdf.model.Model;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Runs one isolated scenario; has no CLI, formatting, or output-file responsibilities.
 */
public final class ScenarioRunner {
  private final Path ontology;

  public ScenarioRunner(Path ontology) {
    this.ontology = ontology;
  }

  public ScenarioResult run(MenuData data, Model asserted, String scenario,
                            Map<String, String> replacements) throws Exception {
    EvidenceResolver evidence = new EvidenceResolver(data, replacements);
    Model accepted = evidence.graph();
    Model inferred = null;
    try (HermitReasonerService reasoner = new HermitReasonerService(ontology, asserted, accepted)) {
      inferred = reasoner.inferred();
      DecisionEngine engine = new DecisionEngine(data, evidence, reasoner);
      Map<String, Map<String, Assessment>> products = new LinkedHashMap<>();
      for (JsonNode product : data.rows("products")) {
        Map<String, Assessment> requirements = new LinkedHashMap<>();
        for (JsonNode requirement : data.rows("dietary_requirements")) {
          String id = requirement.get("id").asText();
          requirements.put(id, engine.assess("products", product.get("id").asText(), id));
        }
        products.put(product.get("id").asText(), requirements);
      }
      return new ScenarioResult(scenario, Map.copyOf(replacements), accepted, inferred,
          engine.menu(scenario), products);
    } catch (Exception | Error failure) {
      accepted.close();
      // Close only in case of a failure. In case of success, the responsibility of closing lies with ScenarioResult
      if (inferred != null) {
        inferred.close();
      }
      throw failure;
    }
  }
}
