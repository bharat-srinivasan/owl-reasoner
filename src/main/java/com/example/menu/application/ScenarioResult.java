package com.example.menu.application;

import com.example.menu.model.Decision;
import com.example.menu.model.Decision.Assessment;
import org.apache.jena.rdf.model.Model;

import java.util.List;
import java.util.Map;

/**
 * Results of one successfully validated, consistent reasoning run.
 */
public record ScenarioResult(
    String scenario,
    Map<String, String> replacements,
    Model accepted,
    Model inferred,
    List<Decision> decisions,
    Map<String, Map<String, Assessment>> products
) implements AutoCloseable {
  @Override
  public void close() {
    accepted.close();
    inferred.close();
  }
}
