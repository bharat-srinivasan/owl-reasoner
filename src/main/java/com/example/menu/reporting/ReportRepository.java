package com.example.menu.reporting;

import com.example.menu.application.ScenarioResult;
import com.example.menu.knowledge.RdfMapper;
import com.example.menu.knowledge.SparqlQueryService;
import com.example.menu.model.Decision;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFDataMgr;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Owns the on-disk report format and the boundary between files and Java objects.
 */
public final class ReportRepository {
  private final ObjectMapper json;
  private final SparqlQueryService queries;
  private final Path queryDirectory;

  public ReportRepository(ObjectMapper json, SparqlQueryService queries, Path queryDirectory) {
    this.json = json;
    this.queries = queries;
    this.queryDirectory = queryDirectory;
  }

  public void writeScenario(Path directory, Model asserted, ScenarioResult result) throws IOException {
    Files.createDirectories(directory);
    RdfMapper.write(asserted, directory.resolve("asserted.ttl"));
    RdfMapper.write(result.accepted(), directory.resolve("accepted-evidence.ttl"));
    RdfMapper.write(result.inferred(), directory.resolve("inferred.ttl"));
    writeJson(directory.resolve("decisions.json"), result.decisions());
    writeJson(directory.resolve("products.json"), result.products());
    writeJson(directory.resolve("scenario.json"), Map.of(
        "scenario", result.scenario(), "replacements", result.replacements(),
        "owl2DlProfile", true, "consistent", true,
        "inferredTypeTripleCount", result.inferred().size(), "policy", "declaration-outcome-agreement-v1"));
    Model combined = RdfMapper.model().add(asserted).add(result.accepted()).add(result.inferred());
    try {
      writeQuery(directory, "ingredient-evidence", combined);
      writeQuery(directory, "inferred-categories", result.inferred());
    } finally {
      combined.close();
    }
  }

  public void writeAllDecisions(Path directory, List<Decision> decisions) throws IOException {
    writeJson(directory.resolve("all-decisions.json"), decisions);
  }

  public List<Decision> readDecisions(Path directory) throws IOException {
    return json.readValue(directory.resolve("decisions.json").toFile(),
        json.getTypeFactory().constructCollectionType(List.class, Decision.class));
  }

  public Model readGraph(Path directory) {
    Model graph = RdfMapper.model();
    try {
      for (String file : List.of("asserted.ttl", "accepted-evidence.ttl", "inferred.ttl")) {
        RDFDataMgr.read(graph, directory.resolve(file).toUri().toString(), Lang.TURTLE);
      }
      return graph;
    } catch (RuntimeException | Error failure) {
      graph.close();
      throw failure;
    }
  }

  private void writeJson(Path file, Object value) throws IOException {
    json.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), value);
  }

  private void writeQuery(Path directory, String name, Model graph) throws IOException {
    try (OutputStream output = Files.newOutputStream(directory.resolve(name + ".txt"))) {
      queries.select(graph, queryDirectory.resolve(name + ".rq"), output);
    }
  }
}
