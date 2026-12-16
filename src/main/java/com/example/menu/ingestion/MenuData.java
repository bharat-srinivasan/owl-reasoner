package com.example.menu.ingestion;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Validated relational input. IDs remain case sensitive and table scoped.
 */
public final class MenuData {
  public static final List<String> TABLES = List.of("sources", "food_categories", "ingredients",
      "dietary_requirements", "guests", "guest_requirements", "products", "product_declarations",
      "product_declaration_items", "recipes", "recipe_components", "catalog_listings", "catalog_labels", "substitutions");
  private final Map<String, List<JsonNode>> tables = new LinkedHashMap<>();

  public MenuData(Path file) throws IOException {
    this(new ObjectMapper().readTree(file.toFile()));
  }

  public MenuData(JsonNode root) {
    for (String table : TABLES) {
      if (!root.path(table).isArray()) throw new IllegalArgumentException("Missing table: " + table);
      List<JsonNode> rows = new ArrayList<>();
      root.get(table).forEach(rows::add);
      Set<String> ids = new HashSet<>();
      for (JsonNode row : rows) {
        if (!row.isObject()) throw new IllegalArgumentException("Invalid row in " + table);
        if (!Set.of("guest_requirements", "product_declaration_items", "recipe_components", "catalog_labels").contains(table)) {
          String id = required(row, "id");
          if (!ids.add(id)) throw new IllegalArgumentException("Duplicate ID in " + table + ": " + id);
        }
      }
      tables.put(table, List.copyOf(rows));
    }
    validate();
  }

  public List<JsonNode> rows(String table) {
    return tables.get(table);
  }

  public JsonNode get(String table, String id) {
    return rows(table).stream().filter(r -> r.path("id").asText().equals(id)).findFirst()
        .orElseThrow(() -> new IllegalArgumentException("Unresolved reference " + table + "/" + id));
  }

  public List<JsonNode> matching(String table, String field, String value) {
    return rows(table).stream().filter(r -> r.path(field).asText().equals(value)).toList();
  }

  public static String required(JsonNode row, String field) {
    if (!row.path(field).isTextual() || row.path(field).asText().isBlank())
      throw new IllegalArgumentException("Missing text field " + field + " in " + row);
    return row.get(field).asText();
  }

  public static String refTable(String field) {
    return switch (field) {
      case "source_id" -> "sources";
      case "parent_category_id", "category_id", "excluded_category_id" -> "food_categories";
      case "guest_id" -> "guests";
      case "requirement_id" -> "dietary_requirements";
      case "product_id", "source_product_id", "replacement_product_id" -> "products";
      case "declaration_id" -> "product_declarations";
      case "ingredient_id" -> "ingredients";
      case "recipe_id" -> "recipes";
      case "listing_id" -> "catalog_listings";
      default -> throw new IllegalArgumentException("Unknown reference field: " + field);
    };
  }

  private void validate() {
    Map<String, List<String>> fields = Map.ofEntries(
        Map.entry("food_categories", List.of("name")), Map.entry("ingredients", List.of("name", "category_id")),
        Map.entry("dietary_requirements", List.of("name", "excluded_category_id")),
        Map.entry("guest_requirements", List.of("guest_id", "requirement_id")),
        Map.entry("product_declarations", List.of("product_id", "source_id", "list_status")),
        Map.entry("product_declaration_items", List.of("declaration_id", "ingredient_id")),
        Map.entry("recipes", List.of("name", "source_id", "list_status")),
        Map.entry("recipe_components", List.of("recipe_id", "component_type", "component_id")),
        Map.entry("catalog_listings", List.of("source_id", "product_id")),
        Map.entry("catalog_labels", List.of("listing_id", "requirement_id")),
        Map.entry("substitutions", List.of("source_product_id", "replacement_product_id")));
    tables.forEach((table, rows) -> rows.forEach(row -> {
      fields.getOrDefault(table, List.of()).forEach(f -> required(row, f));
      row.fields().forEachRemaining(e -> {
        if (e.getKey().endsWith("_id") && !e.getValue().isNull()) {
          String target = e.getKey().equals("component_id") ? required(row, "component_type") : refTable(e.getKey());
          if (!TABLES.contains(target)) throw new IllegalArgumentException("Invalid component table: " + target);
          get(target, required(row, e.getKey()));
        }
      });
      if (row.has("list_status") && !Set.of("complete", "partial").contains(row.get("list_status").asText()))
        throw new IllegalArgumentException("Invalid list_status: " + row);
      if (table.equals("recipe_components") && !Set.of("ingredients", "products", "recipes").contains(row.get("component_type").asText()))
        throw new IllegalArgumentException("Invalid component_type: " + row);
    }));
    for (JsonNode category : rows("food_categories")) categoryCycle(category.path("id").asText(), new HashSet<>());
    for (JsonNode recipe : rows("recipes")) recipeCycle(recipe.path("id").asText(), new HashSet<>());
  }

  private void categoryCycle(String id, Set<String> path) {
    if (!path.add(id)) throw new IllegalArgumentException("Category cycle: " + id);
    JsonNode parent = get("food_categories", id).get("parent_category_id");
    if (parent != null && !parent.isNull()) categoryCycle(parent.asText(), path);
    path.remove(id);
  }

  private void recipeCycle(String id, Set<String> path) {
    if (!path.add(id)) throw new IllegalArgumentException("Recipe cycle: " + id);
    for (JsonNode c : matching("recipe_components", "recipe_id", id))
      if (c.path("component_type").asText().equals("recipes")) recipeCycle(c.path("component_id").asText(), path);
    path.remove(id);
  }
}
