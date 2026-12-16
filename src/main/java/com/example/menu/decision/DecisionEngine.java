package com.example.menu.decision;

import com.example.menu.evidence.EvidenceResolver;
import com.example.menu.ingestion.MenuData;
import com.example.menu.knowledge.HermitReasonerService;
import com.example.menu.knowledge.RdfMapper;
import com.example.menu.model.Decision;
import com.example.menu.model.Decision.Assessment;
import com.example.menu.model.Decision.Outcome;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static com.example.menu.model.Decision.Outcome.SUITABLE;
import static com.example.menu.model.Decision.Outcome.UNKNOWN;
import static com.example.menu.model.Decision.Outcome.UNSUITABLE;

/**
 * Completeness, source agreement, and guest aggregation are application policies.
 */
public final class DecisionEngine {
  private final MenuData data;
  private final EvidenceResolver resolver;
  private final HermitReasonerService reasoner;

  public DecisionEngine(MenuData data, EvidenceResolver resolver, HermitReasonerService reasoner) {
    this.data = data;
    this.resolver = resolver;
    this.reasoner = reasoner;
  }

  public Assessment assess(String table, String id, String requirement) {
    return assess(table, id, requirement, "menu");
  }

  private Assessment assess(String table, String id, String requirement, String path) {
    String category = data.get("dietary_requirements", requirement).get("excluded_category_id").asText();
    if (table.equals("ingredients")) {
      boolean prohibited = reasoner.excluded(id, category);
      String assigned = data.get("ingredients", id).get("category_id").asText();
      boolean direct = reasoner.assertedType(RdfMapper.uri("ingredients", id), RdfMapper.uri("food_categories", category));
      return new Assessment(prohibited ? UNSUITABLE : SUITABLE,
          List.of("ASSERTED: " + path + " → " + id + "; category=" + assigned,
              prohibited ? (direct ? "ASSERTED (HermiT verified): " : "HERMIT INFERRED: ") + id + " belongs to " + category
                  : "POLICY: supplied category coverage accepted; HermiT does not entail " + id + " belongs to " + category), List.of());
    }
    if (table.equals("products")) {
      String product = resolver.product(id);
      String here = path + " → " + id + (product.equals(id) ? "" : " [replaced by " + product + "]");
      List<JsonNode> declarations = data.matching("product_declarations", "product_id", product);
      if (declarations.isEmpty()) return new Assessment(UNKNOWN, List.of(), List.of(here + ": no declaration"));
      List<Assessment> alternatives = new ArrayList<>();
      for (JsonNode d : declarations) {
        String declarationPath = here + " → " + d.get("id").asText() + " [" + d.get("source_id").asText() + "]";
        List<Assessment> items = resolver.declarationIngredients(d.get("id").asText()).stream()
            .map(i -> assess("ingredients", i, requirement, declarationPath)).toList();
        alternatives.add(combine(items, d.get("list_status").asText().equals("complete"), declarationPath));
      }
      List<String> evidence = new ArrayList<>();
      List<String> caveats = new ArrayList<>();
      alternatives.forEach(a -> {
        evidence.addAll(a.evidence());
        caveats.addAll(a.caveats());
      });
      Set<Outcome> outcomes = new HashSet<>();
      alternatives.forEach(a -> outcomes.add(a.outcome()));
      Outcome result = outcomes.size() == 1 ? alternatives.getFirst().outcome() : UNKNOWN;
      Set<Set<String>> lists = new HashSet<>();
      declarations.forEach(d -> lists.add(resolver.declarationIngredients(d.get("id").asText())));
      if (lists.size() > 1)
        caveats.add("DECLARATION DIFFERENCE: " + product + "; all sources retained; requirement outcomes=" + new TreeSet<>(outcomes));
      if (outcomes.size() > 1)
        caveats.add("RELEVANT CONFLICT: no source priority; cannot choose a declaration for " + requirement);
      for (JsonNode listing : data.matching("catalog_listings", "product_id", product)) {
        for (JsonNode label : data.matching("catalog_labels", "listing_id", listing.get("id").asText()))
          if (label.get("requirement_id").asText().equals(requirement)) caveats.add("CATALOG CLAIM ONLY: "
              + listing.get("id").asText() + " / " + listing.get("source_id").asText() + " labels " + product + " " + requirement);
      }
      return new Assessment(result, evidence, caveats);
    }
    List<Assessment> children = new ArrayList<>();
    String recipePath = path + " → " + id + " [" + data.get("recipes", id).get("source_id").asText() + "]";
    for (JsonNode c : data.matching("recipe_components", "recipe_id", id))
      children.add(assess(c.get("component_type").asText(), c.get("component_id").asText(), requirement, recipePath));
    return combine(children, data.get("recipes", id).get("list_status").asText().equals("complete"), recipePath);
  }

  private Assessment combine(List<Assessment> children, boolean complete, String path) {
    List<String> evidence = new ArrayList<>();
    List<String> caveats = new ArrayList<>();
    children.forEach(a -> {
      evidence.addAll(a.evidence());
      caveats.addAll(a.caveats());
    });
    evidence.add("ASSERTED: " + path + "; list_status=" + (complete ? "complete" : "partial"));
    if (!complete) caveats.add("INCOMPLETE: " + path + "; unlisted ingredients may exist");
    Outcome outcome = children.stream().anyMatch(a -> a.outcome() == UNSUITABLE) ? UNSUITABLE
        : !complete || children.stream().anyMatch(a -> a.outcome() == UNKNOWN) ? UNKNOWN : SUITABLE;
    return new Assessment(outcome, evidence, caveats);
  }

  public List<Decision> menu(String scenario) {
    List<Decision> result = new ArrayList<>();
    for (JsonNode recipe : data.rows("recipes"))
      for (JsonNode guest : data.rows("guests")) {
        String recipeId = recipe.get("id").asText(), guestId = guest.get("id").asText();
        Map<String, Assessment> requirements = new LinkedHashMap<>();
        for (JsonNode r : data.matching("guest_requirements", "guest_id", guestId)) {
          String requirement = r.get("requirement_id").asText();
          requirements.put(requirement, assess("recipes", recipeId, requirement));
        }
        Outcome overall = requirements.values().stream().anyMatch(a -> a.outcome() == UNSUITABLE) ? UNSUITABLE
            : requirements.values().stream().anyMatch(a -> a.outcome() == UNKNOWN) ? UNKNOWN : SUITABLE;
        result.add(new Decision(scenario, recipeId, guestId, overall, requirements));
      }
    return result;
  }
}
