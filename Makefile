.DEFAULT_GOAL := help

MVN ?= mvn
INPUT ?= data/menu_data.json
OUTPUT ?= output
SCENARIO_DIR ?= $(OUTPUT)
RECIPE ?= party-salad
GUEST ?= mira
QUERY ?= queries/ingredient-evidence.rq

# Quote the entire Maven property for the shell. Inner double quotes let
# exec-maven-plugin keep paths containing spaces as single application arguments.
shell_quote = '$(subst ','"'"',$(1))'

.PHONY: help compile build test verify demo run explain query deps clean

help:
	@printf '%s\n' \
	  'Menu reasoner tasks:' \
	  '  make compile   Compile Java sources' \
	  '  make build     Package the JAR and run tests (JAR is not standalone)' \
	  '  make test      Run the HermiT integration and policy tests' \
	  '  make demo      Generate original-menu and substitution reports' \
	  '  make run       Alias for demo' \
	  '  make verify    Run tests, then the complete demo' \
	  '  make explain   Display an existing recipe/guest explanation' \
	  '  make query     Run a SELECT query over existing RDF exports' \
	  '  make deps      Display the resolved Maven dependency tree' \
	  '  make clean     Remove target/ and output/; keep dependency cache' \
	  '' \
	  'Overrides: MVN, INPUT, OUTPUT, SCENARIO_DIR, RECIPE, GUEST, QUERY' \
	  'Example: make explain RECIPE=pesto-pasta GUEST=sam SCENARIO_DIR=output/scenarios/S01' \
	  'Run make demo before explain/query. Run tasks from the project directory.'

compile:
	$(MVN) -q compile

build:
	$(MVN) package

test:
	$(MVN) test

# Keep these sequential even when invoked with make -j.
verify:
	$(MAKE) test
	$(MAKE) demo

demo:
	$(MVN) -q compile exec:java $(call shell_quote,-Dexec.args=demo "$(INPUT)" "$(OUTPUT)")

run: demo

# Compile if necessary, but do not silently regenerate the evidence being inspected.
explain:
	$(MVN) -q compile exec:java $(call shell_quote,-Dexec.args=explain "$(RECIPE)" "$(GUEST)" "$(SCENARIO_DIR)")

query:
	$(MVN) -q compile exec:java $(call shell_quote,-Dexec.args=query "$(QUERY)" "$(SCENARIO_DIR)")

deps:
	$(MVN) dependency:tree

clean:
	$(MVN) clean
	rm -rf -- output/
