package com.example.menu;

import com.example.menu.cli.CommandDispatcher;
import com.example.menu.knowledge.RdfMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.riot.RDFDataMgr;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class CliTest {
    @TempDir Path temporary;

    @Test void dispatcherDefaultsToDemoAndPassesOnlyCommandArguments() throws Exception {
        List<List<String>> received = new ArrayList<>();
        CommandDispatcher dispatcher = new CommandDispatcher(Map.of(
            "demo", args -> received.add(List.of(args))));
        dispatcher.run(new String[0]);
        dispatcher.run(new String[] {"demo", "custom input.json", "custom output"});
        assertEquals(List.of(List.of(), List.of("custom input.json", "custom output")), received);
        assertThrows(IllegalArgumentException.class, () -> dispatcher.run(new String[] {"missing"}));
    }

    @Test void helpAndInvalidArgumentsDoNotStartADemo() throws Exception {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        CommandDispatcher app = OwlReasoner.application(new PrintStream(buffer));
        app.run(new String[] {"--help"});
        String help = buffer.toString();
        buffer.reset();
        app.run(new String[] {"help"});
        assertEquals(help, buffer.toString());
        assertTrue(help.contains("demo [input.json] [output-dir]"));
        for (String[] args : List.of(new String[] {"explain"}, new String[] {"query"},
                new String[] {"demo", "a", "b", "c"}, new String[] {"unknown"})) {
            assertThrows(IllegalArgumentException.class, () -> app.run(args));
        }
    }

    @Test void demoExportsIsolatedScenariosAndCommandsReadTheirReports() throws Exception {
        Path directory = temporary.resolve("reports with spaces");
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        CommandDispatcher app = OwlReasoner.application(new PrintStream(buffer));
        app.run(new String[] {"demo", "data/menu_data.json", directory.toString()});
        ObjectMapper json = new ObjectMapper();
        JsonNode all = json.readTree(directory.resolve("all-decisions.json").toFile());
        assertEquals(60, all.size());
        for (String scenario : List.of("original", "S01", "S02", "S03", "S04")) {
            Path scenarioDirectory = scenario.equals("original") ? directory : directory.resolve("scenarios").resolve(scenario);
            assertEquals(12, json.readTree(scenarioDirectory.resolve("decisions.json").toFile()).size());
            JsonNode metadata = json.readTree(scenarioDirectory.resolve("scenario.json").toFile());
            assertEquals(scenario, metadata.get("scenario").asText());
            assertTrue(metadata.get("consistent").asBoolean());
            assertTrue(metadata.get("owl2DlProfile").asBoolean());
            assertTrue(Files.readString(scenarioDirectory.resolve("ingredient-evidence.txt")).contains("D07"));
            Model asserted = RDFDataMgr.loadModel(scenarioDirectory.resolve("asserted.ttl").toUri().toString());
            Model inferred = RDFDataMgr.loadModel(scenarioDirectory.resolve("inferred.ttl").toUri().toString());
            try {
                assertEquals(0, inferred.intersection(asserted).size());
                assertTrue(inferred.contains(inferred.createResource(RdfMapper.uri("ingredients", "parmesan")),
                    org.apache.jena.vocabulary.RDF.type, inferred.createResource(RdfMapper.CAT + "dairy")));
            } finally {
                asserted.close();
                inferred.close();
            }
        }
        Path substitution = directory.resolve("scenarios/S01");
        byte[] before = Files.readAllBytes(substitution.resolve("decisions.json"));
        buffer.reset();
        app.run(new String[] {"explain", "pesto-pasta", "sam", substitution.toString()});
        assertTrue(buffer.toString().contains("S01: pesto-pasta / sam = UNSUITABLE"));
        assertTrue(buffer.toString().contains("vegan = SUITABLE"));
        assertTrue(buffer.toString().contains("nut_free = UNSUITABLE"));
        assertArrayEquals(before, Files.readAllBytes(substitution.resolve("decisions.json")));
        assertThrows(IllegalArgumentException.class, () -> app.run(
            new String[] {"explain", "missing", "sam", substitution.toString()}));
        buffer.reset();
        app.run(new String[] {"query", "queries/ingredient-evidence.rq", directory.toString()});
        assertTrue(buffer.toString().contains("D06"));
        assertTrue(buffer.toString().contains("D07"));
    }
}
