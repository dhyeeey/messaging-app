# 01 — Prerequisites

| Tool | Version | Check |
|---|---|---|
| JDK | **25 LTS (25.0.4)** | `java -version` |
| Maven | 3.9+ | `mvn -version` (its "Java version" line must say 25) |
| Maven Daemon (mvnd) | 1.0.6, optional | `mvnd --version` — faster builds; `scripts\build.ps1` uses it when it is on `PATH` ([below](#faster-builds-with-mvnd-optional)) |
| Docker Desktop | recent, with Compose v2 | `docker compose version` |
| Postman | recent desktop app | for [`../postman-collection`](../postman-collection) |
| Node.js | **24 LTS** | `node -v` — runs the web client ([guide 09](09-running-the-frontend.md)) |
| pnpm | **12.11.2** (pinned in `frontend/package.json`) | `pnpm -v` — enable with `corepack enable` (ships with Node 24), or `npm install -g pnpm@12.11.2` |
| OpenSSL | any 3.x | optional, only for [JWT keys](04-jwt-signing-keys.md); Git for Windows ships one |

## Point Maven at JDK 25 (Windows, PowerShell)

For the current terminal:

```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-25.0.4"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
java -version
mvn -version
```

To make it permanent: *System Properties → Environment Variables*, set `JAVA_HOME` to the JDK 25 folder and put `%JAVA_HOME%\bin` first in `Path`. Restart terminals and the IDE afterwards.

## Faster builds with mvnd (optional)

The [Maven Daemon](https://github.com/apache/maven-mvnd) runs the same `pom.xml` files as `mvn`, but keeps a warm JVM in the background and builds modules in parallel, so repeated builds are much faster. mvnd 1.x embeds Maven 3.9.

1. Download `maven-mvnd-1.0.6-windows-amd64.zip` from the [Maven download page](https://maven.apache.org/download.cgi) and unzip it, e.g. to `C:\tools\maven-mvnd-1.0.6`.
2. Add `C:\tools\maven-mvnd-1.0.6\bin` to `Path` and restart the terminal.
3. Check `mvnd --version`: the "Java version" line must say 25 or later. The daemon uses `JAVA_HOME`; to pin it, create `%USERPROFILE%\.m2\mvnd.properties` with `java.home=C:\\Program Files\\Java\\jdk-25.0.4`.

If `VCRUNTIME140.dll was not found` appears, install the Microsoft Visual C++ x64 redistributable. Use `mvnd` wherever these guides say `mvn` (same arguments). `.\scripts\build.ps1 -NoDaemon` forces plain `mvn`; `mvnd --stop` stops the background daemon (it also exits by itself after 3 hours idle).

## IDE

- Set the project SDK to JDK 25 and the language level to 25.
- Enable annotation processing (Lombok). IntelliJ picks it up from the Maven compiler configuration in `platform-bom/pom.xml`.
- Import the root `pom.xml` as a Maven project.
