# 04 — JWT signing keys

`auth-service` signs access tokens with an **ES256 (P-256)** key. Without configured keys it generates a random one at every start, which logs everybody out on each restart. Create a stable key pair once for local development.

Key files match `*.pem` and are ignored by git. Keep them outside the repo or in an ignored folder such as `.secrets/`.

## Generate with OpenSSL

Git for Windows ships OpenSSL at `C:\Program Files\Git\usr\bin\openssl.exe` (or use Git Bash, where `openssl` is on the path).

```powershell
mkdir .secrets -Force
$openssl = "C:\Program Files\Git\usr\bin\openssl.exe"
& $openssl ecparam -name prime256v1 -genkey -noout -out .secrets/ec-raw.pem
& $openssl pkcs8 -topk8 -nocrypt -in .secrets/ec-raw.pem -out .secrets/jwt-private.pem
& $openssl ec -in .secrets/ec-raw.pem -pubout -out .secrets/jwt-public.pem
Remove-Item .secrets/ec-raw.pem
```

The private key must be **PKCS#8** (`-----BEGIN PRIVATE KEY-----`) and the public key **X.509** (`-----BEGIN PUBLIC KEY-----`).

## Generate with Docker (no local OpenSSL)

```powershell
mkdir .secrets -Force
docker run --rm -v "${PWD}/.secrets:/k" alpine/openssl ecparam -name prime256v1 -genkey -noout -out /k/ec-raw.pem
docker run --rm -v "${PWD}/.secrets:/k" alpine/openssl pkcs8 -topk8 -nocrypt -in /k/ec-raw.pem -out /k/jwt-private.pem
docker run --rm -v "${PWD}/.secrets:/k" alpine/openssl ec -in /k/ec-raw.pem -pubout -out /k/jwt-public.pem
Remove-Item .secrets/ec-raw.pem
```

## Use them

```powershell
$env:JWT_PRIVATE_KEY_PATH = "$PWD\.secrets\jwt-private.pem"
$env:JWT_PUBLIC_KEY_PATH  = "$PWD\.secrets\jwt-public.pem"
```

Set both or neither; setting only one fails startup. On start the log shows `JWT signing key loaded, kid=...`. The `kid` is the key's thumbprint, so it stays the same across restarts.

Verify: `GET http://localhost:8081/.well-known/jwks.json` returns one key with `"kty":"EC"`, `"crv":"P-256"` and that `kid`.

## Verification-code secret

For the same reason, set a stable secret for hashing verification codes:

```powershell
$env:OTP_HMAC_SECRET = "<any long random string>"
```

Generate one with a cryptographic random source (PowerShell 7):

```powershell
[Convert]::ToBase64String([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
```

or `& "C:\Program Files\Git\usr\bin\openssl.exe" rand -base64 32`.

## Production

Keys come from a secret store (External Secrets in Kubernetes), never from the repo. Key rotation with several published `kid`s is not implemented yet.
