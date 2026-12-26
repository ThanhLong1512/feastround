.DEFAULT_GOAL := help
.PHONY: help env up down clean ps logs smoke run test test-ci verify fmt fmt-check secrets hooks api client token

COMPOSE := docker compose --env-file .env -f deploy/local/docker-compose.yml
# make up PROFILES=full,obs overrides COMPOSE_PROFILES from .env
PROFILES ?=
MVN := ./mvnw --batch-mode --no-transfer-progress

help: ## List the commands
	@grep -E '^[a-z-]+:.*## ' $(MAKEFILE_LIST) | sed 's/:.*## /|/' | awk -F'|' '{printf "  make %-10s %s\n", $$1, $$2}'

env: ## Create .env, or add the variables .env.example gained since (never overwrites)
	@tools/dev/sync-env.sh

up: env ## Start the local infrastructure and wait until it is healthy
	$(if $(PROFILES),COMPOSE_PROFILES=$(PROFILES)) $(COMPOSE) up -d --wait
	@# --wait does not wait for one-shot jobs: wait for the Keycloak imports when they are part of it
	@jobs=$$($(if $(PROFILES),COMPOSE_PROFILES=$(PROFILES)) $(COMPOSE) config --services | grep -x 'keycloak-config\|keycloak-config-local' || true); \
	  if [ -n "$$jobs" ]; then echo "Waiting for the Keycloak realm import..."; \
	  $(if $(PROFILES),COMPOSE_PROFILES=$(PROFILES)) $(COMPOSE) wait $$jobs >/dev/null || { echo "The Keycloak realm import failed: make logs"; exit 1; }; fi

down: env ## Stop the local infrastructure, keep the data
	$(COMPOSE) --profile '*' down

clean: env ## Stop the local infrastructure and delete its data
	$(COMPOSE) --profile '*' down --volumes

ps: env ## Show the local containers
	$(COMPOSE) --profile '*' ps

logs: env ## Follow the logs of the local containers
	$(COMPOSE) --profile '*' logs -f

token: ## Print an access token of a demo user: make token AS=host.q1 (CLAIMS=1 decodes it)
	@tools/dev/token.sh $(or $(AS),$(error Usage: make token AS=diner|host.q1|manager|admin)) $(if $(CLAIMS),--claims)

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

client: ## Generate the TypeScript API client from the specs and type-check it
	pnpm install --frozen-lockfile
	pnpm generate
	pnpm typecheck

secrets: ## Scan the working tree for secrets
	gitleaks dir . --redact --no-banner
