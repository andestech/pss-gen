# Regression tests; run-tests.sh describes a test and how it is checked.
#   make                               every suite, with the jar
#   make bin                           every suite, with the native executable
#   make SUITES=issues                 the named suites only
#   make TESTS=samples/test_hello_world   the named tests or suites only
#   make clean                         removes the outputs of the tests
#   make compare BASE=<jar|vX.Y.Z> [NEW=<jar>]   runs the tests with two versions and reports
#                                      the differences (compare-versions.sh); a tag BASE is the
#                                      jar of that release, downloaded once; NEW defaults to the
#                                      jar of this checkout; SUITES and TESTS select the tests
#   make random                        runs the cases of random/ and reports the values drawn
#                                      and the run time (random-report.py); they have no
#                                      expected result. CASES names the cases, SOLVERS and
#                                      SEEDS the runs of each case, TIMEOUT the seconds per run
#   make random-bin                    the same, with the native executable
# Build the jar (and for "make bin" the native executable) with "make -C src" first.
SHELL := /bin/bash

TESTS_DIR := $(abspath $(dir $(lastword $(MAKEFILE_LIST))))

include $(TESTS_DIR)/../make/common.mk

SUITES ?= samples issues cli errors
TESTS  ?= $(SUITES)

RUN_TESTS = $(TESTS_DIR)/run-tests.sh
COMPARE = $(TESTS_DIR)/compare-versions.sh

NEW ?= $(PSSGEN_JAR_PATH)
COMPARE_DIR = $(PSS_HOME)/build/compare
TAG_RE = ^v(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$$

PYTHON ?= python3
RANDOM_REPORT = $(PYTHON) $(TESTS_DIR)/random-report.py
RANDOM_DIR = $(PSS_HOME)/build/random
CASES ?=
SOLVERS ?= uniform retry propagate
SEEDS ?= 1234
TIMEOUT ?= 300
RANDOM_ARGS = --solvers $(SOLVERS) --seeds $(SEEDS) --timeout $(TIMEOUT) $(if $(CASES),--cases $(CASES))

PSSGEN_JAR = $(JAVA) -classpath $(PSSGEN_JAR_PATH):$(ANTLR4_JAR_PATH) PSSGenMain

.PHONY: all bin clean compare random random-bin

all:
	@test -f $(PSSGEN_JAR_PATH) || { echo "No $(PSSGEN_JAR_PATH); run 'make -C src' first." >&2; exit 2; }
	@cd $(TESTS_DIR) && PSSGEN='$(PSSGEN_JAR)' $(RUN_TESTS) $(TESTS)

bin:
	@test -x $(PSSGEN_BIN_PATH) || { echo "No $(PSSGEN_BIN_PATH); run 'make -C src bin' first." >&2; exit 2; }
	@cd $(TESTS_DIR) && PSSGEN='$(PSSGEN_BIN_PATH)' $(RUN_TESTS) $(TESTS)

clean:
	@cd $(TESTS_DIR) && $(RUN_TESTS) --clean $(TESTS)

random:
	@test -f $(PSSGEN_JAR_PATH) || { echo "No $(PSSGEN_JAR_PATH); run 'make -C src' first." >&2; exit 2; }
	@$(RANDOM_REPORT) --cmd '$(PSSGEN_JAR)' --out $(RANDOM_DIR)/$(PSSGEN_NAME) $(RANDOM_ARGS)

random-bin:
	@test -x $(PSSGEN_BIN_PATH) || { echo "No $(PSSGEN_BIN_PATH); run 'make -C src bin' first." >&2; exit 2; }
	@$(RANDOM_REPORT) --cmd '$(PSSGEN_BIN_PATH)' --out $(RANDOM_DIR)/$(PSSGEN_NAME)_bin $(RANDOM_ARGS)

# The repository slug (owner/name) is GITHUB_REPOSITORY, else the URL of origin, https or ssh form.
compare:
	@test -n '$(BASE)' || { echo "usage: make compare BASE=<jar|vX.Y.Z> [NEW=<jar>] [SUITES=...|TESTS=...]" >&2; exit 2; }
	@test -f '$(NEW)' || { echo "No $(NEW); run 'make -C src' first or set NEW=<jar>." >&2; exit 2; }
	@set -e; base='$(BASE)'; golden=""; \
	if [[ "$$base" =~ $(TAG_RE) ]]; then \
	    tag=$$base; jar=$(COMPARE_DIR)/jars/pssgen_$$tag.jar; golden="--golden-rev $$tag"; \
	    if [[ ! -f "$$jar" ]]; then \
	        slug="$$GITHUB_REPOSITORY"; \
	        [[ -n "$$slug" ]] || slug=$$(git -C $(PSS_HOME) remote get-url origin | sed -E 's#^(https?://[^/]+/|ssh://[^/]+/|[^@/]+@[^:/]+:)##; s#\.git$$##'); \
	        mkdir -p $(COMPARE_DIR)/jars; \
	        curl -fsSL -o "$$jar.part" "https://github.com/$$slug/releases/download/$$tag/pssgen_$$tag.jar"; \
	        mv "$$jar.part" "$$jar"; \
	    fi; \
	    base_name=$$tag; \
	else \
	    jar=$$base; test -f "$$jar" || { echo "No such jar: $$jar" >&2; exit 2; }; \
	    base_name=$$(basename "$$jar" .jar); \
	fi; \
	new_name=$$(basename '$(NEW)' .jar); \
	cd $(TESTS_DIR) && $(COMPARE) \
	    --base-cmd "$(JAVA) -classpath $$jar:$(ANTLR4_JAR_PATH) PSSGenMain" \
	    --new-cmd "$(JAVA) -classpath $(NEW):$(ANTLR4_JAR_PATH) PSSGenMain" \
	    --base-name "$$base_name" --new-name "$$new_name" \
	    --out "$(COMPARE_DIR)/$${base_name}_vs_$${new_name}" $$golden $(TESTS)
