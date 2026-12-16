package com.example.menu;

import com.example.menu.decision.DecisionEngine;
import com.example.menu.evidence.EvidenceResolver;
import com.example.menu.ingestion.MenuData;
import com.example.menu.knowledge.*;
import com.example.menu.model.Decision;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import org.apache.jena.rdf.model.*;
import org.apache.jena.vocabulary.RDF;
import org.junit.jupiter.api.*;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.util.*;
import static com.example.menu.model.Decision.Outcome.*;
import static org.junit.jupiter.api.Assertions.*;

class MenuReasonerTest {
    private static MenuData data;
    private static Model asserted;
    private static EvidenceResolver evidence;
    private static HermitReasonerService reasoner;
    private static DecisionEngine engine;
    @BeforeAll static void setup() throws Exception {
        data = new MenuData(Path.of("data/menu_data.json"));
        asserted = new RdfMapper().map(data);
        evidence = new EvidenceResolver(data, Map.of());
        reasoner = new HermitReasonerService(Path.of("ontology/food-ontology.owl"), asserted, evidence.graph());
        engine = new DecisionEngine(data, evidence, reasoner);
    }
    @AfterAll static void close() { if (reasoner != null) reasoner.close(); }
    @Test void hermitDerivesUnassertedCategoryAndDishTypes() {
        String parmesan = RdfMapper.uri("ingredients", "parmesan"), dairy = RdfMapper.CAT + "dairy";
        assertFalse(reasoner.assertedType(parmesan, dairy));
        assertTrue(reasoner.entails(parmesan, dairy));
        assertTrue(reasoner.excluded("parmesan", "animal"));
        String salad = RdfMapper.uri("recipes", "party-salad");
        assertFalse(reasoner.assertedType(salad, RdfMapper.V + "DairyContainingDish"));
        assertTrue(reasoner.entails(salad, RdfMapper.V + "DairyContainingDish"));
        assertFalse(reasoner.entails(RdfMapper.uri("recipes", "creamy-bowl"), RdfMapper.V + "DairyContainingDish"));
    }
    @Test void inferredExportDoesNotRepeatAssertedTypes() {
        Model inferred = reasoner.inferred();
        assertTrue(inferred.contains(inferred.createResource(RdfMapper.uri("ingredients", "parmesan")), RDF.type,
            inferred.createResource(RdfMapper.CAT + "dairy")));
        assertEquals(0, inferred.intersection(asserted).size());
    }
    @Test void inconsistentOntologyStopsDecisionProcessing() {
        Model inconsistent = RdfMapper.model().add(asserted);
        inconsistent.createResource(RdfMapper.CAT + "cheese").addProperty(
            org.apache.jena.vocabulary.OWL.disjointWith, inconsistent.createResource(RdfMapper.CAT + "dairy"));
        var error = assertThrows(IllegalArgumentException.class, () ->
            new HermitReasonerService(Path.of("ontology/food-ontology.owl"), inconsistent, evidence.graph()));
        assertTrue(error.getMessage().contains("Inconsistent ontology"));
    }
    @Test void originalMenuMatchesExpectedMatrix() {
        var decisions = engine.menu("original");
        assertEquals(12, decisions.size());
        for (Decision d : decisions) assertEquals(switch (d.recipe()) {
            case "creamy-bowl" -> SUITABLE; case "chickpea-stew" -> UNKNOWN; default -> UNSUITABLE;
        }, d.outcome(), d.toString());
    }
    @Test void nestedEvidenceRetainsDeclarationAndSource() {
        var a = engine.assess("recipes", "party-salad", "vegan");
        assertTrue(a.evidence().stream().anyMatch(s -> s.contains("party-salad [recipe-card] → pesto-pasta [recipe-card] → basil-pesto → D01 [maker-sheet] → parmesan")));
        assertTrue(a.evidence().stream().anyMatch(s -> s.equals("HERMIT INFERRED: parmesan belongs to animal")));
    }
    @Test void conflictingDeclarationsAreRequirementSpecific() {
        assertEquals(UNKNOWN, engine.assess("products", "tomato-sauce", "vegan").outcome());
        assertEquals(UNKNOWN, engine.assess("products", "tomato-sauce", "dairy_free").outcome());
        assertEquals(SUITABLE, engine.assess("products", "tomato-sauce", "nut_free").outcome());
        var a = engine.assess("products", "tomato-sauce", "vegan");
        assertTrue(a.evidence().stream().anyMatch(s -> s.contains("D06 [maker-sheet]")));
        assertTrue(a.evidence().stream().anyMatch(s -> s.contains("D07 [supplier-sheet]")));
        assertTrue(a.caveats().stream().anyMatch(s -> s.contains("RELEVANT CONFLICT")));
        assertFalse(evidence.accepted("products", "tomato-sauce", "test").containsKey("cow_milk"));
    }
    @Test void catalogClaimDoesNotOverrideDeclaration() {
        var a = engine.assess("products", "basil-pesto", "vegan");
        assertEquals(UNSUITABLE, a.outcome());
        assertTrue(a.caveats().stream().anyMatch(s -> s.contains("CATALOG CLAIM ONLY") && s.contains("shop-a")));
    }
    @Test void substitutionsAreIsolatedAndPropagateThroughNestedRecipes() throws Exception {
        for (var substitution : data.rows("substitutions")) {
            String id = substitution.get("id").asText();
            var resolver = new EvidenceResolver(data, Map.of(substitution.get("source_product_id").asText(), substitution.get("replacement_product_id").asText()));
            try (var r = new HermitReasonerService(Path.of("ontology/food-ontology.owl"), asserted, resolver.graph())) {
                var e = new DecisionEngine(data, resolver, r);
                if (id.equals("S01")) {
                    assertEquals(SUITABLE, e.assess("recipes", "pesto-pasta", "vegan").outcome());
                    assertEquals(UNSUITABLE, e.assess("recipes", "party-salad", "nut_free").outcome());
                    assertTrue(r.entails(RdfMapper.uri("recipes", "party-salad"), RdfMapper.V + "NutContainingDish"));
                    assertFalse(r.entails(RdfMapper.uri("recipes", "party-salad"), RdfMapper.V + "DairyContainingDish"));
                    assertEquals(UNSUITABLE, e.menu(id).stream().filter(d -> d.recipe().equals("pesto-pasta") && d.guest().equals("sam")).findFirst().orElseThrow().outcome());
                } else if (id.equals("S02")) {
                    for (String req : List.of("vegan", "dairy_free", "nut_free")) assertEquals(SUITABLE, e.assess("recipes", "party-salad", req).outcome());
                } else if (id.equals("S03")) {
                    assertEquals(SUITABLE, e.assess("recipes", "chickpea-stew", "vegan").outcome());
                } else {
                    assertEquals(UNKNOWN, e.assess("recipes", "chickpea-stew", "vegan").outcome());
                    assertEquals(SUITABLE, e.assess("recipes", "chickpea-stew", "nut_free").outcome());
                }
            }
        }
        assertEquals(UNSUITABLE, engine.assess("recipes", "party-salad", "vegan").outcome());
    }
    @Test void sparqlRetrievesBothSources() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new SparqlQueryService().select(asserted, Path.of("queries/ingredient-evidence.rq"), out);
        assertTrue(out.toString().contains("D06")); assertTrue(out.toString().contains("D07"));
    }
    @Test void partialListWithKnownProhibitedIngredientIsUnsuitable() throws Exception {
        ObjectNode root = input();
        ((ObjectNode) root.withArray("product_declarations").get(0)).put("list_status", "partial");
        MenuData modified = new MenuData(root);
        var resolver = new EvidenceResolver(modified, Map.of());
        try (var r = new HermitReasonerService(Path.of("ontology/food-ontology.owl"), new RdfMapper().map(modified), resolver.graph())) {
            var e = new DecisionEngine(modified, resolver, r);
            assertEquals(UNSUITABLE, e.assess("products", "basil-pesto", "vegan").outcome());
            assertEquals(UNKNOWN, e.assess("products", "basil-pesto", "nut_free").outcome());
        }
    }
    @Test void missingDeclarationIsUnknown() throws Exception {
        ObjectNode root = input();
        root.withArray("product_declarations").remove(3);
        ArrayNode items = root.withArray("product_declaration_items");
        for (int i = items.size() - 1; i >= 0; i--) if (items.get(i).get("declaration_id").asText().equals("D04")) items.remove(i);
        MenuData modified = new MenuData(root);
        var resolver = new EvidenceResolver(modified, Map.of());
        try (var r = new HermitReasonerService(Path.of("ontology/food-ontology.owl"), new RdfMapper().map(modified), resolver.graph())) {
            assertEquals(UNKNOWN, new DecisionEngine(modified, resolver, r).assess("recipes", "chickpea-stew", "vegan").outcome());
        }
    }
    @Test void rejectsBrokenReferencesAndInvalidStatuses() throws Exception {
        ObjectNode root = input();
        ((ObjectNode) root.withArray("ingredients").get(0)).put("category_id", "missing");
        assertThrows(IllegalArgumentException.class, () -> new MenuData(root));
        ObjectNode badStatus = input();
        ((ObjectNode) badStatus.withArray("recipes").get(0)).put("list_status", "maybe");
        assertThrows(IllegalArgumentException.class, () -> new MenuData(badStatus));
    }
    @Test void rejectsCyclesAndDuplicateIds() throws Exception {
        ObjectNode root = input();
        root.withArray("recipe_components").addObject().put("recipe_id", "pesto-pasta").put("component_type", "recipes").put("component_id", "party-salad");
        assertThrows(IllegalArgumentException.class, () -> new MenuData(root));
        ObjectNode categories = input();
        ((ObjectNode) categories.withArray("food_categories").get(0)).put("parent_category_id", "cheese");
        assertThrows(IllegalArgumentException.class, () -> new MenuData(categories));
        ObjectNode duplicate = input();
        duplicate.withArray("ingredients").add(duplicate.withArray("ingredients").get(0).deepCopy());
        assertThrows(IllegalArgumentException.class, () -> new MenuData(duplicate));
    }
    private static ObjectNode input() throws Exception { return (ObjectNode) new ObjectMapper().readTree(Path.of("data/menu_data.json").toFile()); }
}
