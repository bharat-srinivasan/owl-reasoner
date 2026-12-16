package com.example.menu.knowledge;

import org.apache.jena.query.Query;
import org.apache.jena.query.QueryExecution;
import org.apache.jena.query.QueryExecutionFactory;
import org.apache.jena.query.QueryFactory;
import org.apache.jena.query.ResultSetFormatter;
import org.apache.jena.rdf.model.Model;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * SPARQL reads materialized facts; it does not perform HermiT reasoning.
 */
public final class SparqlQueryService {
  public void select(Model graph, Path queryFile, OutputStream output) throws IOException {
    Query query = QueryFactory.create(Files.readString(queryFile));
    if (!query.isSelectType()) throw new IllegalArgumentException("Only SELECT queries are supported");
    try (QueryExecution execution = QueryExecutionFactory.create(query, graph)) {
      ResultSetFormatter.out(output, execution.execSelect(), query);
    }
  }
}
