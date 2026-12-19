.DEFAULT_GOAL := help
.PHONY: help env up down clean ps logs smoke run test test-ci verify fmt fmt-check secrets hooks api

COMPOSE := docker compose --env-file .env -f deploy/local/docker-compose.yml
# make up PROFILES=full,obs overrides COMPOSE_PROFILES from .env
PROFILES ?=
MVN := ./mvnw --batch-mode --no-transfer-progress

help: ## List the commands
	@grep -E '^[a-z-]+:.*## ' $(MAKEFILE_LIST) | sed 's/:.*## /|/' | awk -F'|' '{printf "  make %-10s %s\n", $$1, $$2}'

env: ## Create .env from .env.example if it does not exist
	@test -f .env || { cp .env.example .env; echo "Created .env from .env.example (local defaults only)."; }

up: env ## Start the local infrastructure and wait until it is healthy
	$(if $(PROFILES),COMPOSE_PROFILES=$(PROFILES)) $(COMPOSE) up -d --wait

down: env ## Stop the local infrastructure, keep the data
	$(COMPOSE) --profile '*' down

clean: env ## Stop the local infrastructure and delete its data
	$(COMPOSE) --profile '*' down --volumes

ps: env ## Show the local containers
	$(COMPOSE) --profile '*' ps

logs: env ## Follow the logs of the local containers
	$(COMPOSE) --profile '*' logs -f

smoke: ## Check that the running local infrastructure works
	deploy/local/smoke.sh

run: env ## Run one service against make up, e.g. make run SERVICE=booking
	@test -n "$(SERVICE)" || { echo "Usage: make run SERVICE=booking"; exit 1; }
	$(MVN) --quiet install -DskipTests -pl services/$(SERVICE)-service -am
	set -a && . ./.env && set +a && $(MVN) -pl services/$(SERVICE)-service spring-boot:run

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

api: ## Lint the OpenAPI specs and test the rules (BASE=origin/main also checks breaking changes)
	tools/ci/test-api.sh
	tools/ci/check-api.sh $(BASE)

secrets: ## Scan the working tree for secrets
	gitleaks dir . --redact --no-banner
