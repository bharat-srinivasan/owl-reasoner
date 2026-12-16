package com.example.menu.knowledge;

import org.apache.jena.rdf.model.Model;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFDataMgr;
import org.apache.jena.vocabulary.RDF;
import org.semanticweb.HermiT.ReasonerFactory;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;
import org.semanticweb.owlapi.profiles.OWL2DLProfile;
import org.semanticweb.owlapi.reasoner.InferenceType;
import org.semanticweb.owlapi.reasoner.OWLReasoner;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.file.Path;

/**
 * All category and dish type entailments are queried from HermiT, never hand-coded.
 */
public final class HermitReasonerService implements AutoCloseable {
  private final OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
  private final OWLDataFactory factory = manager.getOWLDataFactory();
  private final OWLOntology ontology;
  private final OWLReasoner reasoner;

  public HermitReasonerService(Path ontologyFile, Model asserted, Model accepted) throws Exception {
    // The ontology file is loaded into combined before the source and accepted graphs are added.
    Model combined = RdfMapper.model();
    try (InputStream input = java.nio.file.Files.newInputStream(ontologyFile)) {
      RDFDataMgr.read(combined, input, Lang.TURTLE);
    }
    // 1. Combine ontology definitions and facts.
    combined.add(asserted).add(accepted);
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    RDFDataMgr.write(bytes, combined, Lang.TURTLE);
    // 2. Load the combined RDF into OWL API.
    try (InputStream input = new ByteArrayInputStream(bytes.toByteArray())) {
      ontology = manager.loadOntologyFromOntologyDocument(input);
    }
    // 3. Validate the OWL profile.
    var profile = new OWL2DLProfile().checkOntology(ontology);
    if (!profile.isInProfile()) throw new IllegalArgumentException("Not OWL 2 DL: " + profile.getViolations());
    // 4. Create the actual reasoner.
    reasoner = new ReasonerFactory().createReasoner(ontology);
    // 5. Reject logical inconsistency.
    if (!reasoner.isConsistent()) {
      reasoner.dispose();
      throw new IllegalArgumentException("Inconsistent ontology");
    }
    // 6. Prepare class hierarchy and individual classifications.
    reasoner.precomputeInferences(InferenceType.CLASS_HIERARCHY, InferenceType.CLASS_ASSERTIONS);
  }

  public boolean entails(String individual, String category) {
    return reasoner.isEntailed(factory.getOWLClassAssertionAxiom(factory.getOWLClass(IRI.create(category)),
        factory.getOWLNamedIndividual(IRI.create(individual))));
  }

  public boolean excluded(String ingredient, String category) {
    return entails(RdfMapper.uri("ingredients", ingredient), RdfMapper.uri("food_categories", category));
  }

  public boolean assertedType(String individual, String category) {
    return ontology.containsAxiom(factory.getOWLClassAssertionAxiom(factory.getOWLClass(IRI.create(category)),
        factory.getOWLNamedIndividual(IRI.create(individual))));
  }

  public Model inferred() {
    Model m = RdfMapper.model();
    ontology.individualsInSignature().forEach(individual -> reasoner.getTypes(individual, false).entities()
        .filter(type -> !type.isOWLThing())
        .filter(type -> !ontology.containsAxiom(factory.getOWLClassAssertionAxiom(type, individual)))
        .forEach(type -> m.createResource(individual.getIRI().toString()).addProperty(RDF.type, m.createResource(type.getIRI().toString()))));
    return m;
  }

  @Override
  public void close() {
    reasoner.dispose();
  }
}
