.PHONY: build test up up-monitoring down smoke logs k8s-deploy k8s-delete

build:            ## compile and package all services
	mvn -B -DskipTests package

test:             ## run unit + integration tests
	mvn -B verify

up:               ## start the whole platform with Docker Compose
	docker compose up -d --build --wait

up-monitoring:    ## platform + Prometheus + Grafana
	docker compose --profile monitoring up -d --build --wait

down:
	docker compose --profile monitoring down -v

smoke:            ## end-to-end test against the running stack
	./scripts/smoke-test.sh http://localhost:8080

logs:
	docker compose logs -f --tail=100

k8s-deploy:       ## deploy to the current kubectl context (e.g. minikube)
	kubectl apply -k k8s/

k8s-delete:
	kubectl delete -k k8s/
