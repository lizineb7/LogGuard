# One-command control of the LogGuard lab (guide 14.4). Needs make and bash (Linux, macOS, WSL, Git Bash).
# On Windows PowerShell without make, run the same docker compose commands by hand (see README).

COMPOSE = docker compose -f deploy/docker-compose.yml
SIM     = $(COMPOSE) run --rm --no-deps simulator

.PHONY: up down logs ps attack stuffing compromise spike incident slow

up:          ## build and start everything, wait until the platform answers
	./up.sh

down:        ## stop everything and delete the data (clean state)
	./down.sh

logs:        ## follow the platform log (Ctrl+C to stop)
	$(COMPOSE) logs -f --tail=100 loguard

ps:          ## state of the containers
	$(COMPOSE) ps

attack:      ## brute force from 203.0.113.66 -> one BRUTE_FORCE alert + one email
	$(SIM) brute-force 203.0.113.66 40

stuffing:    ## many user names from one IP -> BRUTE_FORCE
	$(SIM) credential-stuffing 203.0.113.77

compromise:  ## 4 failed logins then a correct one -> SUSPICIOUS_LOGIN
	$(SIM) compromise 198.51.100.23

spike:       ## 500 requests on the website -> traffic spike on the dashboards
	$(SIM) spike

incident:    ## api-service fails 60% of the time for 45 s -> ERROR_BURST
	$(SIM) error-burst

slow:        ## api-service becomes slow for 90 s -> LATENCY_SPIKE
	$(SIM) slow api-service
