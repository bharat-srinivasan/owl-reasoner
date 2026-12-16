package com.example.menu.cli;

import com.example.menu.knowledge.SparqlQueryService;
import com.example.menu.reporting.ReportRepository;
import org.apache.jena.rdf.model.Model;

import java.io.OutputStream;
import java.nio.file.Path;

public final class QueryCommand implements Command {
  private final ReportRepository reports;
  private final SparqlQueryService queries;
  private final OutputStream output;

  public QueryCommand(ReportRepository reports, SparqlQueryService queries, OutputStream output) {
    this.reports = reports;
    this.queries = queries;
    this.output = output;
  }

  @Override
  public void execute(String[] arguments) throws Exception {
    if (arguments.length < 1 || arguments.length > 2) {
      throw new IllegalArgumentException("query requires a query file and optional scenario directory");
    }
    Path directory = Path.of(arguments.length > 1 ? arguments[1] : "output");
    Model graph = reports.readGraph(directory);
    try {
      queries.select(graph, Path.of(arguments[0]), output);
    } finally {
      graph.close();
    }
  }
}
