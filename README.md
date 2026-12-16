# Can everyone eat this menu?

A runnable Java POC using RDF, OWL API, **HermiT**, and SPARQL. It loads the supplied synthetic records, classifies ingredients and dishes with a real OWL reasoner, and reports dietary decisions with evidence and uncertainty.

See [DATA.md](DATA.md) for a walkthrough of the input tables, relationships, source declarations, and substitution examples.

Use [DEMO.md](DEMO.md) for the panel-ready 120-minute walkthrough, including architecture, design choices, commands, expected outcomes, live input changes, and discussion points.

## Run

Requirements: JDK 21 or newer and Maven. The project targets Java 21 and has been exercised on the installed Oracle JDK 25.0.4 with Maven 3.10.2. Run commands from this project directory.

With Make installed, use the task shortcuts:

```sh
make help
make verify                 # Tests, then all demo scenarios
make explain               # Party salad / Mira in the original menu
make explain RECIPE=pesto-pasta GUEST=sam SCENARIO_DIR=output/scenarios/S01
make query
make demo INPUT=data/menu_data.json OUTPUT=output-experiment
```

Other tasks: `make compile`, `make build` (package and test), `make test`,
`make run` (alias for demo), `make deps`, and `make clean`.
`make clean` runs Maven clean, then removes `output/`, including generated reports
and workshop copies. It keeps the dependency cache and leaves custom output
directories untouched. Plain `mvn clean` only removes Maven build artifacts.
Run `make demo` to regenerate results after cleaning.
`explain` and `query` read existing demo outputs; they do not
regenerate them. Override `QUERY` to select another query file and `SCENARIO_DIR`
to inspect another scenario. The query command reads the union of the three RDF
exports; the demo's `inferred-categories.txt` is queried from inferred facts only.

Equivalent direct Maven commands:

```sh
mvn test
mvn -q compile exec:java -Dexec.args="demo"
mvn -q exec:java -Dexec.args="explain party-salad mira"
mvn -q exec:java -Dexec.args="explain pesto-pasta sam output/scenarios/S01"
mvn -q exec:java -Dexec.args="query queries/ingredient-evidence.rq"
```

To use modified input without overwriting the default demo output:

```sh
mvn -q compile exec:java -Dexec.args="demo data/menu_data.json output-experiment"
```

Maven downloads dependencies on the first run. `.mvn/maven.config` uses an ignored project-local dependency cache and `.mvn/settings.xml` to avoid requiring the workstation's corporate Maven configuration. If your network requires a corporate mirror, adapt that project settings file. No global Maven settings are changed.

## Expected original-menu results

| Dish | Mira: Vegan | Leo: Dairy-free | Sam: Vegan + Nut-free |
| --- | --- | --- | --- |
| Pesto pasta | UNSUITABLE | UNSUITABLE | UNSUITABLE |
| Creamy bowl | SUITABLE | SUITABLE | SUITABLE |
| Party salad | UNSUITABLE | UNSUITABLE | UNSUITABLE |
| Chickpea stew | UNKNOWN | UNKNOWN | UNKNOWN |

The demo also evaluates every supplied substitution independently, replacing every occurrence of its source product, including occurrences in nested recipes:

- **S01, basil pesto → cashew pesto:** pesto pasta and party salad become suitable for Mira and Leo; Sam still cannot eat them because of cashew.
- **S02, basil pesto → simple dressing:** pesto pasta and party salad become suitable for all three guests.
- **S03, house sauce → simple dressing:** chickpea stew becomes suitable for all three guests.
- **S04, house sauce → tomato sauce:** chickpea stew remains unknown for all guests because each has a vegan or dairy-free requirement. Its nut-free assessment is suitable under the policy.

Unchanged dishes are still shown in each scenario to make the before/after tables comparable. Scenarios never accumulate substitutions.

## What is generated?

```text
output/
├── asserted.ttl                Source RDF, including every declaration
├── accepted-evidence.ttl       Java-derived ingredient links and paths
├── inferred.ttl                Additional HermiT-inferred individual types
├── decisions.json              Original recipe × guest decisions and explanations
├── products.json               Every product × dietary requirement assessment
├── scenario.json               Policy ID, replacement map, profile/consistency results
├── ingredient-evidence.txt     Executed SPARQL evidence query
├── inferred-categories.txt     Executed query against inferred facts only
├── all-decisions.json          All five scenarios (60 guest/recipe decisions)
└── scenarios/S01 ... S04/       Separate equivalent artifacts for each substitution
```

`asserted.ttl` always preserves original source records, including in substitution folders. In those folders, `accepted-evidence.ttl` is a hypothetical scenario view; `scenario.json` identifies the replacement, and ingredient paths label it explicitly. Do not interpret a union of these graphs as a rewritten source menu.

Outputs are rebuilt on each successful run and ignored by Git. A failed run can leave outputs from a preceding run; only use outputs after the command finishes successfully. Fresh output directories are recommended for changed input. Removed substitution IDs can leave old directories; `all-decisions.json` and the current input define the scenarios for the latest run.

No database is used. Jena models and HermiT state live in memory; Turtle and JSON files persist on disk.

## RDF → OWL → inference

`RdfMapper` converts JSON records into RDF. IDs are case-sensitive, table-scoped, and encoded in IRIs. Raw fields are retained as OWL annotation properties so source metadata does not acquire accidental logical meaning. Selected relationships such as `hasComponent`, `hasDeclaration`, and `declaresIngredient` are object properties. Categories are classes, not category individuals.

For example, source facts state:

```turtle
@prefix cat: <https://example.org/menu/category/> .
@prefix ingredient: <https://example.org/menu/ingredients/> .
@prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .

ingredient:parmesan a cat:cheese .
cat:cheese rdfs:subClassOf cat:dairy .
cat:dairy rdfs:subClassOf cat:animal .
```

The category hierarchy is generated from input. `ontology/food-ontology.owl` supplies dish definitions, expressed in Turtle despite its `.owl` extension:

```text
DairyContainingDish ≡ Recipe AND (hasAcceptedIngredient SOME dairy)
AnimalDerivedContainingDish ≡ Recipe AND (hasAcceptedIngredient SOME animal)
NutContainingDish ≡ Recipe AND (hasAcceptedIngredient SOME nut)
```

Java expands recipes and creates accepted ingredient links. For products, only ingredients listed by **every available declaration** enter this accepted intersection. Missing declarations contribute no accepted links. Partial lists may still contribute known ingredients, but completeness remains unresolved.

`HermitReasonerService` combines the source RDF, accepted links, and ontology; validates OWL 2 DL profile conformance; checks consistency; and queries HermiT for individual types. HermiT derives Parmesan's Dairy/Animal membership and the dairy-containing classification of party salad. The exporter writes additional inferred types only, not all possible OWL consequences.

These entailments are tested to be **absent from asserted facts and present after reasoning**. No Java category-hierarchy traversal substitutes for OWL inference.

## Decision policy: declaration-outcome-agreement-v1

The application evaluates each requirement independently, rather than merging product declarations or choosing a preferred source.

1. For each declared ingredient, ask HermiT whether it belongs to the requirement's excluded category.
2. Within one declaration or recipe: any known excluded ingredient means `UNSUITABLE`; otherwise partial lists or unknown children mean `UNKNOWN`; otherwise `SUITABLE`.
3. For a product with multiple declarations: evaluate each separately. If their outcomes agree, return that outcome. If outcomes differ, return `UNKNOWN`. No declarations means `UNKNOWN`.
4. Record differing ingredient lists even if they yield the same requirement outcome. Catalog claims are displayed with listing/source IDs but never override ingredient evidence.
5. Combine a guest's requirements: any `UNSUITABLE` wins; otherwise any `UNKNOWN` wins; otherwise `SUITABLE`.

For tomato sauce, D06 supports vegan/dairy-free suitability while D07 lists milk. Those results are unknown. Both complete lists support nut-free suitability, so that requirement is suitable. A separate, undisputed excluded ingredient elsewhere in a recipe can still make the whole recipe unsuitable despite another component being unknown.

**Completeness assumption:** The input explicitly says its category assignments and hierarchy cover the dietary categories relevant to this sample. We accept that coverage, each ingredient's assigned category, and source `complete` flags for this POC. Under this application assumption, absence of an entailed excluded category can support suitability for a fully enumerated path. This is not an OWL proof of negation and does not generalize to arbitrary incomplete classifications. If adapting the dataset beyond that contract, add classification-completeness evidence or return unknown.

Agreement across declarations is a policy choice, not objective verification of source truth. In particular, all declarations can establish unsuitability via different excluded ingredients even if their accepted intersection yields no excluded ingredient. A business decision therefore need not correspond to an inferred `*ContainingDish` class. Partial-vs-complete disagreements also remain conservative under this rule.

OWL uses open-world semantics; missing statements do not establish their negation. It also does not impose a unique-name assumption. See the [W3C OWL primer](https://www.w3.org/TR/owl2-primer/).

## Where to read the code

| File/module | Responsibility |
| --- | --- |
| `OwlReasoner.java` | Entry point and dependency wiring (composition root) |
| `cli/CommandDispatcher.java` | Dispatches names to `Command` implementations |
| `cli/DemoCommand.java`, `ExplainCommand.java`, `QueryCommand.java` | Validate arguments and invoke the corresponding operation |
| `application/DemoService.java` | Coordinates the original menu and independent substitutions |
| `application/ScenarioRunner.java` | Runs one scenario and owns its HermiT lifecycle |
| `application/ScenarioResult.java` | Carries scenario results and owns their temporary RDF models |
| `reporting/ReportRepository.java` | Writes RDF/JSON/query artifacts and reads saved reports |
| `reporting/ConsoleReporter.java` | Formats help, tables, and explanations |
| `ingestion/MenuData.java` | JSON loading, required fields, references, duplicate IDs, statuses, cycles |
| `knowledge/RdfMapper.java` | Source RDF mapping and Turtle serialization |
| `knowledge/HermitReasonerService.java` | Ontology loading, profile checks, HermiT lifecycle, inferred type export |
| `knowledge/SparqlQueryService.java` | SELECT queries over materialized RDF |
| `evidence/EvidenceResolver.java` | Accepted ingredient intersections and nested paths |
| `decision/DecisionEngine.java` | Requirement evaluation, conflicts, completeness, catalog caveats |
| `model/Decision.java` | Result and assessment records |
| `src/test/.../MenuReasonerTest.java` | Inference, evidence, policy, substitution, SPARQL, and validation tests |
| `src/test/.../CliTest.java` | Command dispatch, argument validation, report exports, explanation/query integration |

The CLI uses the **Command pattern**: a dispatcher looks up a `Command` by name,
and each handler validates its own arguments. Constructor injection keeps the
handlers separate from scenario execution, file storage, and console formatting.
`OwlReasoner` is the composition root that wires these objects without a dependency
injection framework. `ScenarioRunner` returns results rather than writing files;
`DemoService` coordinates it with the report repository and console reporter.
Adding a command requires a handler and a registration, not another branch in the
entry point. Existing Makefile tasks and CLI arguments are unchanged.

Explanations are application-built evidence traces with ASSERTED, HERMIT INFERRED, and POLICY labels. They are not minimal formal justifications from HermiT. Loading and inference export stay inside the reasoner service rather than adding separate one-method wrapper classes.

## Libraries and compatibility

| Library | Pinned version | Role |
| --- | --- | --- |
| OWL API | 5.1.7 | Ontology manipulation and reasoner interfaces |
| HermiT | 1.4.3.517 | OWL reasoning |
| Apache Jena ARQ | 4.10.0 | RDF and SPARQL |
| Jackson | 2.17.2 | JSON |
| JUnit Jupiter | 5.10.3 | Tests |
| SLF4J API/simple | 1.7.36 | Logging |
| Commons Codec | 1.16.0 | Shared dependency aligned with Jena |
| Caffeine | 3.1.8 | Shared cache dependency aligned with Jena |

HermiT's [published POM](https://central.sonatype.com/artifact/net.sourceforge.owlapi/org.semanticweb.hermit/1.4.3.517) specifies OWL API 5.1.7. These are compatibility pins, not latest-version claims. OWL API's older transitive Commons Codec initially caused a missing `MurmurHash3` class in Jena; explicit shared dependency versions resolve that conflict. The runtime combination is verified through integration tests. This POC has not undergone production dependency/security certification.

OWL API can log a warning that no `OWLOntologyIRIMapper` service is installed. This local ontology has no imports and does not need an external IRI mapper.

## Why a reasoner? Which profile?

RDF gives stable identities, relationships, and queryable provenance. OWL adds reusable logical semantics. HermiT derives classifications from those semantics. SPARQL retrieves facts; a basic query does not automatically perform OWL entailment. Java remains responsible for the source and completeness policy.

The [W3C profile specification](https://www.w3.org/TR/owl2-profiles/) defines restricted OWL subsets with different computational properties:

| Profile | Useful focus | Example engine/approach |
| --- | --- | --- |
| OWL 2 EL | Large taxonomies and existential class relationships with tractable classification | [ELK](https://github.com/liveontologies/elk-reasoner), which implements a fragment of EL |
| OWL 2 RL | Rule-oriented reasoning and materialization over RDF | [RDFox](https://docs.oxfordsemantic.tech/5.1.0/reasoning.html); consult its documented supported axioms |
| OWL 2 QL | Query rewriting over large relational datasets | Database-backed ontology query rewriting; not implemented here |
| OWL 2 DL | Richer description-logic expressivity with decidable reasoning | [HermiT](https://www.hermit-reasoner.com/) |

We validate DL conformance and use HermiT directly through OWL API. This small model does not demonstrate that full DL expressivity is necessary; its existential definitions may fit narrower fragments. HermiT makes a clear, inspectable demonstration and leaves room to experiment with richer axioms. No claims of EL/RL performance or conformance are made for this implementation.

For this fixed menu, ordinary Java traversal and category lookup would be simpler. Recommend OWL when independently maintained taxonomies, reusable definitions, interoperability, and logical validation justify its complexity. It does not solve missing ingredient data or source trust.

## Scope and limitations

Single-process CLI; no triple store, REST API, SHACL, UI, incremental reasoning, trust ranking, cross-contact model, or production allergen assurance. Structural validation is Java code. The ontology does not invent disjointness between supplied categories. Therefore conflicting source declarations are evidence disagreements, not automatically OWL inconsistency.

See [DEMO.md](DEMO.md) for the repeatable panel walkthrough and [OVERVIEW.md](OVERVIEW.md) for the design overview and implementation mapping.
