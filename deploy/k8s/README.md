# Operator custom resources

These manifests are **stubs** for a real cluster. They are not applied by Helm. Install the operators first, then apply this directory, then install the platform chart.

Look up current operator versions at install time. The APIs below matched CloudNativePG `postgresql.cnpg.io/v1`, Strimzi `kafka.strimzi.io/v1` (Kafka 4.3.1 / operator 1.3.x), KEDA `keda.sh/v1alpha1`, and valkey-io `ValkeyCluster` `valkey.io/v1alpha1` (alpha — expect the CRD to move).

## 1. Operators

Choose operator versions compatible with your cluster before running these commands.

```powershell
# ingress-nginx
helm repo add ingress-nginx https://kubernetes.github.io/ingress-nginx
helm upgrade --install ingress-nginx ingress-nginx/ingress-nginx -n ingress-nginx --create-namespace

# CloudNativePG
kubectl apply --server-side -f https://raw.githubusercontent.com/cloudnative-pg/cloudnative-pg/release-1.27/releases/cnpg-1.27.0.yaml

# Strimzi
kubectl create namespace kafka
kubectl apply -f https://strimzi.io/install/latest?namespace=kafka -n kafka

# KEDA
helm repo add kedacore https://kedacore.github.io/charts
helm upgrade --install keda kedacore/keda -n keda --create-namespace

# Valkey operator (alpha)
# Follow https://github.com/valkey-io/valkey-operator — API may change.
```

Namespace for the app: `messaging`.

```powershell
kubectl create namespace messaging
```

## 2. Secrets (not committed)

Copy [app-secrets.yaml.example](app-secrets.yaml.example), fill real values, apply. Never commit the filled file.

Supply the JWT signing key pair in the `private.pem` and `public.pem` fields of `messaging-jwt`. CNPG creates `messaging-pg-app` (`username` / `password`) when the Cluster is ready.

## 3. Data plane

```powershell
kubectl apply -n messaging -f deploy/k8s/postgres.yaml
kubectl apply -n messaging -f deploy/k8s/kafka.yaml
kubectl apply -n messaging -f deploy/k8s/valkey.yaml
kubectl apply -n messaging -f deploy/k8s/kafka-topics.yaml
```

Wait until Postgres, Kafka and Valkey report Ready before `helm upgrade --install`.

## 4. What the apps expect

| Env / host | Comes from |
|---|---|
| `DB_URL` `jdbc:postgresql://messaging-pg-pooler:5432/messaging` | CNPG Pooler |
| `messaging-pg-app` secret | CNPG Cluster bootstrap |
| `KAFKA_BOOTSTRAP=messaging-kafka-kafka-bootstrap:9092` | Strimzi |
| `VALKEY_HOST=messaging-valkey` | ValkeyCluster service name — confirm after the operator is installed |
| `messaging-jwt`, `messaging-app` | [app-secrets.yaml.example](app-secrets.yaml.example) |

Apps currently use Spring Data Redis **standalone** (`VALKEY_HOST` / `VALKEY_PORT`). Sharded Pub/Sub (`SPUBLISH`) works on a cluster node; switching to `spring.data.redis.cluster.nodes` is a follow-up once the operator's DNS layout is confirmed.

`SPRING_KAFKA_ADMIN_AUTO_CREATE=false` because topics are `KafkaTopic` CRs here.
