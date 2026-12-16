package com.example.menu.evidence;

import com.example.menu.ingestion.MenuData;
import com.example.menu.knowledge.RdfMapper;
import com.fasterxml.jackson.databind.JsonNode;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.Property;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.vocabulary.OWL;
import org.apache.jena.vocabulary.RDF;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Application-derived closure. Only ingredients present in every declaration are accepted.
 */
public final class EvidenceResolver {
  private final MenuData data;
  private final Map<String, String> replacements;

  public EvidenceResolver(MenuData data, Map<String, String> replacements) {
    this.data = data;
    this.replacements = Map.copyOf(replacements);
  }

  public String product(String id) {
    return replacements.getOrDefault(id, id);
  }

  public Set<String> declarationIngredients(String id) {
    Set<String> result = new TreeSet<>();
    data.matching("product_declaration_items", "declaration_id", id)
        .forEach(r -> result.add(r.get("ingredient_id").asText()));
    return result;
  }

  public Map<String, List<String>> accepted(String table, String id, String path) {
    Map<String, List<String>> result = new TreeMap<>();
    if (table.equals("ingredients")) {
      result.put(id, new ArrayList<>(List.of(path + " → " + id)));
      return result;
    }
    if (table.equals("products")) {
      String effective = product(id);
      String productPath = path + " → " + id + (effective.equals(id) ? "" : " [replaced by " + effective + "]");
      List<JsonNode> declarations = data.matching("product_declarations", "product_id", effective);
      Set<String> intersection = null;
      for (JsonNode d : declarations) {
        Set<String> ingredients = declarationIngredients(d.get("id").asText());
        if (intersection == null) intersection = ingredients;
        else intersection.retainAll(ingredients);
      }
      if (intersection != null) for (String ingredient : intersection) {
        List<String> paths = new ArrayList<>();
        for (JsonNode d : declarations)
          paths.add(productPath + " → " + d.get("id").asText()
              + " (" + d.get("source_id").asText() + ") → " + ingredient);
        result.put(ingredient, paths);
      }
    } else {
      String recipePath = path + " → " + id + " [" + data.get("recipes", id).get("source_id").asText() + "]";
      for (JsonNode c : data.matching("recipe_components", "recipe_id", id)) {
        Map<String, List<String>> child = accepted(c.get("component_type").asText(), c.get("component_id").asText(), recipePath);
        child.forEach((ingredient, paths) -> result.computeIfAbsent(ingredient, k -> new ArrayList<>()).addAll(paths));
      }
    }
    return result;
  }

  public Model graph() {
    Model m = RdfMapper.model();
    Property accepted = m.createProperty(RdfMapper.V + "hasAcceptedIngredient");
    accepted.addProperty(RDF.type, OWL.ObjectProperty);
    Property evidencePath = m.createProperty(RdfMapper.V + "acceptedEvidencePath");
    evidencePath.addProperty(RDF.type, OWL.AnnotationProperty);
    for (JsonNode recipe : data.rows("recipes")) {
      String id = recipe.get("id").asText();
      Resource dish = m.createResource(RdfMapper.uri("recipes", id));
      accepted("recipes", id, "menu").forEach((ingredient, paths) -> {
        dish.addProperty(accepted, m.createResource(RdfMapper.uri("ingredients", ingredient)));
        paths.forEach(p -> dish.addProperty(evidencePath, p));
      });
    }
    return m;
  }
}
