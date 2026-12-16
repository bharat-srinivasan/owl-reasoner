package com.example.menu.knowledge;

import com.example.menu.ingestion.MenuData;
import com.fasterxml.jackson.databind.JsonNode;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.Property;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFDataMgr;
import org.apache.jena.vocabulary.OWL;
import org.apache.jena.vocabulary.OWL2;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Maps source records without resolving competing claims.
 */
public final class RdfMapper {
  public static final String BASE = "https://example.org/menu/";
  public static final String V = BASE + "vocab/";
  public static final String CAT = BASE + "category/";

  public static String uri(String table, String id) {
    return (table.equals("food_categories") ? CAT : BASE + table + "/")
        + URLEncoder.encode(id, StandardCharsets.UTF_8).replace("+", "%20");
  }

  public static Model model() {
    Model m = ModelFactory.createDefaultModel();
    m.setNsPrefix("food", V);
    m.setNsPrefix("cat", CAT);
    m.setNsPrefix("rdf", RDF.uri);
    m.setNsPrefix("rdfs", RDFS.uri);
    m.setNsPrefix("owl", OWL.NS);
    return m;
  }

  public Model map(MenuData data) {
    Model m = model();
    for (String table : MenuData.TABLES) {
      int index = 0;
      for (JsonNode row : data.rows(table)) {
        String id = row.has("id") ? row.get("id").asText() : "row-" + (++index);
        Resource s = m.createResource(uri(table, id));
        if (table.equals("food_categories")) {
          s.addProperty(RDF.type, OWL.Class);
          if (!row.path("parent_category_id").isNull() && row.has("parent_category_id"))
            s.addProperty(RDFS.subClassOf, m.createResource(uri(table, row.get("parent_category_id").asText())));
        } else {
          String type = switch (table) {
            case "recipes" -> "Recipe";
            case "products" -> "Product";
            case "product_declarations" -> "IngredientDeclaration";
            default -> "Record_" + table;
          };
          Resource clazz = m.createResource(V + type).addProperty(RDF.type, OWL.Class);
          s.addProperty(RDF.type, clazz).addProperty(RDF.type, OWL2.NamedIndividual);
        }
        if (row.has("name")) s.addProperty(RDFS.label, row.get("name").asText());
        // Raw fields are annotations, preserving provenance without imposing OWL business semantics.
        row.fields().forEachRemaining(e -> {
          if (e.getValue().isNull()) return;
          Property p = m.createProperty(V + e.getKey());
          p.addProperty(RDF.type, OWL.AnnotationProperty);
          if (e.getKey().endsWith("_id")) {
            String target = e.getKey().equals("component_id") ? row.get("component_type").asText() : MenuData.refTable(e.getKey());
            s.addProperty(p, m.createResource(uri(target, e.getValue().asText())));
          } else s.addProperty(p, e.getValue().asText());
        });
        if (table.equals("ingredients"))
          s.addProperty(RDF.type, m.createResource(uri("food_categories", row.get("category_id").asText())));
        if (table.equals("recipe_components"))
          link(m, "recipes", row.get("recipe_id").asText(), "hasComponent", row.get("component_type").asText(), row.get("component_id").asText());
        if (table.equals("product_declarations"))
          link(m, "products", row.get("product_id").asText(), "hasDeclaration", table, id);
        if (table.equals("product_declaration_items"))
          link(m, "product_declarations", row.get("declaration_id").asText(), "declaresIngredient", "ingredients", row.get("ingredient_id").asText());
      }
    }
    return m;
  }

  private void link(Model m, String st, String sid, String p, String ot, String oid) {
    Property property = m.createProperty(V + p);
    property.addProperty(RDF.type, OWL.ObjectProperty);
    m.createResource(uri(st, sid)).addProperty(property, m.createResource(uri(ot, oid)));
  }

  public static void write(Model m, Path path) throws IOException {
    Files.createDirectories(path.toAbsolutePath().getParent());
    try (OutputStream out = Files.newOutputStream(path)) {
      RDFDataMgr.write(out, m, Lang.TURTLE);
    }
  }
}
