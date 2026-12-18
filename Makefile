.DEFAULT_GOAL := help
.PHONY: help up down test test-ci verify fmt fmt-check secrets hooks

COMPOSE_FILE := deploy/local/docker-compose.yml
MVN := ./mvnw --batch-mode --no-transfer-progress

help: ## List the commands
	@grep -E '^[a-z-]+:.*## ' $(MAKEFILE_LIST) | sed 's/:.*## /|/' | awk -F'|' '{printf "  make %-10s %s\n", $$1, $$2}'

up: ## Start the local infrastructure (added in S1-01)
	@test -f $(COMPOSE_FILE) || { echo "$(COMPOSE_FILE) does not exist yet: it arrives with S1-01."; exit 1; }
	docker compose -f $(COMPOSE_FILE) up -d --wait

down: ## Stop the local infrastructure
	@test -f $(COMPOSE_FILE) || { echo "$(COMPOSE_FILE) does not exist yet: it arrives with S1-01."; exit 1; }
	docker compose -f $(COMPOSE_FILE) down

test: ## Run the unit tests
	$(MVN) test

test-ci: ## Test the scripts in tools/ci
	tools/ci/test.sh

verify: ## Build, test and check formatting (MODULES=a,b limits it)
	$(MVN) verify $(if $(MODULES),-pl $(MODULES) -am -amd)

fmt: ## Format Java and POM files
	$(MVN) spotless:apply

fmt-check: ## Check formatting without changing files
	$(MVN) --quiet spotless:check

hooks: ## Install the git hooks (secrets, formatting, commit message)
	lefthook install

secrets: ## Scan the working tree for secrets
	gitleaks dir . --redact --no-banner
