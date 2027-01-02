jenesis-repository
==================

[![release](https://img.shields.io/github/v/release/jenesis/jenesis-repository?label=release)](https://github.com/jenesis/jenesis-repository/releases/latest)
![build](https://github.com/jenesis/jenesis-repository/actions/workflows/build.yml/badge.svg)

> ### [Jenesis](https://jenesis.build) - a modern Java build tool
> _Java-native config, everything the JDK provides built in, with `module-info.java` treated as a feature, not an afterthought._

**An artifact repository.** It serves npm, PyPI, Go, Cargo, NuGet, RubyGems, Debian, RPM, apk, Conda, Conan,
CocoaPods, Composer, Swift, Helm, Homebrew, Hugging Face, Terraform, winget, Ivy - and Maven, OCI, raw and the
Jenesis module layout.

It is dual-layout at its core: the same artifacts resolve under the Maven layout, so any Maven, Gradle or
Jenesis build finds them, and under the Jenesis module layout, so a modular build resolves them by module
name - publish a modular jar once and both ecosystems resolve it. It is also a standards-compliant OCI
registry over the same store, so `docker push` works against it too.

Beside the repository it serves a remote build cache over the same store, in the Jenesis build tool's own
protocol, Gradle's HTTP build cache, the Maven build-cache extension's layout and Bazel's HTTP remote cache, so a
build on a second machine takes a step's output from the cache instead of running the step again.

A publish can be screened against OSV, the GitHub Advisory Database and the OpenSSF malicious-packages records -
each switched on in the first boot's wizard, since none reaches out unasked: a package at or above the configured
severity, or one a malicious-package record names, is refused or withheld for review, the console's review queue
says why and releases it, and a configured endpoint hears of it as a signed webhook. What a
coordinate cannot show - the packages in an image's base layer - a scanner run in CI reports through
`POST /api/findings/report`, and the image is withheld the same way.

Every format, storage backend, importer and console panel is a `ServiceLoader` plugin over one
content-addressed store, so every format that keeps its bytes in the shared `blobs/` namespace dedupes against the others: an npm tarball and a PyPI
wheel of identical bytes are stored once, and one reference scan answers for all of them.

📖 **The user documentation lives at [jenesis.build/repository](https://jenesis.build/repository/)** -
deploying it, the formats, storage backends, proxying, authentication, import, observability and the
console. What follows is for people working *on* this repository.

## Building and running

The build tool is a git submodule (`build/jenesis` symlinks into `build/.upstream`), so populate it once
after cloning:

```bash
git submodule update --init                          # the pinned build tool
java build/jenesis/Make.java build                # build everything
java build/jenesis/Make.java +source+store+s3 build   # one module and its dependencies
```

Run the server against the filesystem backend - `source/bundle` is the launchable module that
carries every layout, backend, importer and the console; `source/server` on its own `requires` none of
them and has nothing to serve:

```bash
JENREPO_AUTH=false JENREPO_FILESYSTEM_ROOT=/var/lib/jenesis-repository \
  java -Djenesis.execute.module=source+bundle build/jenesis/Execute.java
```

The server discovers whatever is on its module path at startup, so a narrower deployment is a launcher
whose `requires` name only the modules it should speak. Authentication is enforced by default; a real
deployment starts from `JENREPO_BOOTSTRAP_KEY` (a well-formed `jenk_<tenant>.<secret><checksum>` key that
`java -Djenesis.execute.module=source+server-spi build/jenesis/Execute.java` mints and the server provisions at boot) and issues its keys through `/api/credentials`, while `JENREPO_AUTH=false` is the
shortcut for local work. **The web console runs in that same process**, on the same port: the launcher
above scans it in, so it answers under `/ui/` beside the repository's own routes, and `/` redirects there. It used to be a
second entry point on port 8081, which is why an older reading of this file describes one. The `dev`
profile swaps its OAuth sign-in for a built-in `admin`/`admin` form login:

```bash
SPRING_PROFILES_ACTIVE=dev JENREPO_FILESYSTEM_ROOT=/var/lib/jenesis-repository \
  java -Djenesis.execute.module=source+bundle build/jenesis/Execute.java
```

The profile also lets the session cookie travel over plain http, which it must to survive a sign-in without
TLS. That used to be a variable an operator set (`JENREPO_UI_SECURE_COOKIE=false`); a switch that turns session
hardening off in a deployment is not one worth having, so it belongs to the profile that already means "this
is not a deployment".

The image is built by the build rather than by a hand-written `Dockerfile`: `source/bundle` requires every
implementation, its `bundle=true` packaging emits the resolved runtime closure, and its `docker=` packaging
line makes `stage` write a ready-to-build context. `java -Djenesis.test.skip=true build/jenesis/Make.java
release/custom/plugin.images` stages it, builds `jenesis-repository:latest` from it and packages the Helm chart in
`deploy/helm/jenesis`; adding `-Djenesis.make.profiles=hub -Djenesis.release.publish=true` publishes both to Docker
Hub, which is what the `Publish the image and chart` workflow runs. The goal is `plugins/images`, a build module named
in `jenesis.plugins.properties` as a releaser of the whole project and configured in
`build.jenesis/plugin-images.properties` - an example of
extending the Jenesis build with a module of one's own, and the same module any build of this product publishes its
images with.
There was a `Dockerfile` here that re-ran the whole build inside Docker - a second mechanism for a job the
shared one does - and the deployment settings it carried (`JENREPO_FILESYSTEM_ROOT=/data`, a `VOLUME`) belong
to a deployment's own descriptor, which can make them conditional on the storage backend where an image cannot:
a baked-in `VOLUME` cannot be un-declared by a consumer, so an object-store deployment would create an anonymous
volume on every run that it never writes to. So the image declares no store root: name one with
`JENREPO_FILESYSTEM_ROOT` and mount a volume there, or select an object store.

### Exchanging a CI token for a key

A CI job needs no stored key: it exchanges the OIDC id-token its platform issues for a short-lived one. The
endpoint is an OAuth 2.0 Token Exchange ([RFC 8693](https://www.rfc-editor.org/rfc/rfc8693)) token endpoint,
`POST /api/token`, open to a caller without a key because the signed token is what authenticates it. A token is
admitted by a trust of the tenant (`/api/trusts`, **Keyless CI** in the console), which names the issuer, the
audience and the subject it accepts and the grant and lifetime of the key it issues.

```bash
curl -s https://repository.example.com/api/token \
  -d grant_type=urn:ietf:params:oauth:grant-type:token-exchange \
  -d subject_token_type=urn:ietf:params:oauth:token-type:id_token \
  --data-urlencode subject_token="$ID_TOKEN" \
  --data-urlencode resource=https://repository.example.com/repository/acme/releases/
```

```json
{"access_token":"jenk_acme.…","issued_token_type":"urn:ietf:params:oauth:token-type:access_token","token_type":"Bearer","expires_in":3600}
```

The `access_token` is a key like any other, presented as `Authorization: Bearer <key>` until `expires_in` seconds
have passed. The request is `application/x-www-form-urlencoded`, and every answer carries
`Cache-Control: no-store`.

| Parameter | |
|---|---|
| `grant_type` | Required: `urn:ietf:params:oauth:grant-type:token-exchange`. |
| `subject_token` | Required: the id-token, in the request body only. |
| `subject_token_type` | Required: `urn:ietf:params:oauth:token-type:id_token` or `urn:ietf:params:oauth:token-type:jwt`. |
| `resource` | The URL the key will be used against: a repository's (`https://host/repository/<tenant>/<repository>/`, likewise `/v2/` and `/staging/`) or the build cache's (`https://host/build/<tenant>/`). The tenant whose trusts judge the token is the one the deployment's routing serves that URL for, so a client that knows the URL needs no parameter of this server's own. It is an absolute URI without a fragment under the address clients reach the deployment at (`public-url`, a trusted proxy's forwarded host, else the request's `Host`). |
| `audience` | The tenant by name, the RFC's logical name of the target, for a client that holds the name rather than a URL. |
| `tenant` | The tenant by name under this server's own parameter, in the body or as `?tenant=`. The three may be combined and repeated while they name one tenant; a request naming none gets the deployment's default tenant. |
| `requested_token_type` | Optional: `urn:ietf:params:oauth:token-type:access_token`, the one kind issued. |
| `scope` | Refused (`invalid_scope`): a key carries the grant of the trust that admitted the token. |
| `actor_token`, `actor_token_type` | Refused (`invalid_request`): no delegation is recorded. |
| anything else | Ignored; a parameter sent without a value counts as omitted. |

A refusal is `400` with `{"error":"…","error_description":"…"}` as RFC 6749 section 5.2 lays it out:

| `error` | When |
|---|---|
| `invalid_request` | A required parameter is missing or repeated, a token type is not one of the above, the body is not a form, the query string carries anything but `tenant` - or the token matches no trust of the tenant, which RFC 8693 section 2.2.2 gives this code. |
| `unsupported_grant_type` | `grant_type` names another grant. A deployment without the `source/oidc` module answers this code with `501`. |
| `invalid_target` | A `resource` that is not a URL of this server or names no tenant it serves, an `audience` or `tenant` that is not a tenant name, or targets naming different tenants. |
| `invalid_scope` | A `scope`. |

`deploy/` carries the rest of what a deployment needs besides the image: the Helm chart, and a template for each of
Google Cloud, AWS, Azure and Scaleway that provisions that cloud's object store and runs the published image over
it. `deploy/README.md` says what each one takes.

### Dependency versions, and the ones held back

Every dependency's version and checksum is an entry in `build.jenesis/pin-repository.properties`, which every
module imports through `jenesis.dependency.boms` in `jenesis.properties`; no descriptor pins anything of its own. A refresh rewrites the file through the
build tool - `java -Xmx4g -Djenesis.dependency.pin=versions -Djenesis.test.skip=true -Djenesis.plugin.images=false
-Djenesis.pin.file=build.jenesis/pin-repository.properties -Djenesis.pin.groups=main,launcher build/jenesis/Make.java pin`,
which writes the client's `launcher` group into the file beside the main group and leaves the dry release
`pin` runs without building the image - and the writer keeps no
comments, so the versions deliberately held below what a `-Djenesis.resolver.maven=stable` refresh proposes are
listed here with the reason. A refresh that moves one of these is reverted by hand before it is committed:

- **`commons-fileupload` 1.5.** 1.6.0's module descriptor requires `servlet.api` and `portlet.api` without
  `static`, which its own POM marks provided, so a module-path boot layer fails on a module nothing carries.
- **The Maven 3 libraries 3.9.16**, `maven-artifact` and the `maven-model`, `maven-model-builder`,
  `maven-builder-support` and `maven-resolver-provider` Maven Resolver reaches. `maven-model` and
  `maven-model-builder` split `org.apache.maven.model.merge` (`ModelMerger` and `MavenModelMerger`) in every release;
  3.10.0's jars name themselves in their manifests, so they go on the module path, where a package two modules hold
  refuses the layer. 3.9.16's name nothing; versatile requires `maven-artifact` as `org.apache.maven.v3.artifact`,
  which an alias gives it. `maven-repository-metadata`, which splits `org.apache.maven.artifact.repository.metadata`
  with `maven-artifact`, is excluded: the closure resolver reads and writes no `maven-metadata.xml`.
- **The Jenesis Launcher 0.6.3**, `build.jenesis.launcher`, which the `jenrepo` client's launcher jar runs on. The
  launcher module asks for the newest release, so the pin is what holds it, imported into the client's `launcher`
  group, which the refresh names in `jenesis.pin.groups`. It stays at a release no older than the one the build tool's
  executable jars require.
- **WireMock 4.0.0-beta.38**, the whole `org.wiremock` family. The 4.x beta is used by decision; the stable line
  is 3.x, so a stable refresh would move back to it.

## Module layout

Every module is a Java module under `source/`, and the split into `spi` and implementations is the extension
seam: a plugin implements an SPI and is discovered by `ServiceLoader`, never by the core naming it.

| Path | Module |
|------|--------|
| `source/server`, `source/server-spi` | The format-neutral dispatcher: routing, auth, the publish edge, the pull-through serve loop, and the `/api` surface. Knows no layout. |
| `source/store/{spi,filesystem,s3,gcs,azure}` | The content-addressed store and its backends. |
| `source/format/*` | One module per format, each a plugin, and the `java` repository type, which composes Maven's layout with the module layout. `{spi,maven,java,oci,raw,jenesis,lifecycle,ivy}` are the published-tree ones; the rest - npm, PyPI, Go, Cargo, NuGet, gems, Debian, RPM, apk, Conda, Conan, CocoaPods, Composer, Swift, Helm, Homebrew, Hugging Face, Terraform, winget - keep their bytes in the shared `blobs/` namespace. `signing` is the OpenPGP release signing three of them share. |
| `source/importer/*`, and the importer most formats carry | Migration connectors that walk another repository and replay each asset through the owning format's real publish path. |
| `source/proxy` | The upstream fetcher behind pull-through caching, with revalidation and a negative cache. |
| `source/walk/{spi,store}`, `source/gc/{spi,store}` | The resumable artifact walk, and mark-sweep garbage collection over it. |
| `source/ui` | The web console (`/ui/`) and its design system. |
| `source/auth/ldap` | Console sign-in against an LDAP or Active Directory server, with the directory's groups reconciled into the deployment's group memberships. |
| `source/oidc`, `source/ratelimit`, `source/usage` | Sign-in, the request-rate ceiling, and credential-usage tracking. |
| `source/observation/spi`, `source/posture/spi`, `source/icon/spi` | Observation hooks, security-posture advisories, and console iconography. |
| `source/gate/store`, `source/gate-wiring`, `source/compliance/*` | The publish gate: the Maven and OCI inspectors that name what a publish is, the OSV, GitHub and OpenSSF feeds (off until an operator switches them on), policy-as-code and attestation admission, the scheduled rescan, signature verification, and the review queue where a hold is released. |
| `source/webhook`, `source/webhook-web`, `source/outbox` | Signed, retried webhooks for what was published, held, released or refused, and the surface that retries a parked delivery. |
| `source/findings/store`, `source/health/store` | The findings and maintainer-health ledgers the gate and its screens read. |
| `source/cache/{server,storage,protocol}` | The build cache, served beside the repository: the server, its storage in a segment of the artifact store, and one module per wire protocol it speaks - the Jenesis build tool's, Gradle's HTTP build cache, the Maven build-cache extension's and Bazel's HTTP remote cache. |
| `source/feed`, `source/bundle` | The advisory feed, and the launchable module. |
| `test/kit/*` | The contract test kits: `test/kit/contract` is the shared census, and `store`, `walk`, `format`, `importer` and the rest each carry one family's contract. |

Each family's kit under `test/kit/` carries the contract tests an implementation must pass, so a new backend or
format is validated against the same suite the built-in ones are.

## Writing a plugin

A plugin is a module that `provides` one of the SPIs above. Two rules make the seam work:

- **Implement the contract, then run its test kit.** `test/kit/*` exists so an implementation proves it
  behaves like the ones already shipping - a store backend that passes the store contract is one the server
  can drive without knowing which it got.
- **A publish screen is a `PublishInterceptor`.** It sees the artifact once it is stored content-addressed but
  before any pointer is linked, returns a verdict, and can withhold an already-linked path on read. The
  publish gate (`source/gate/store`) is one, armed by `source/gate-wiring`; a composition without the wiring
  screens nothing and accepts every upload.

`AGENTS.md` carries the working conventions for this repository.

## Tests

```bash
java build/jenesis/Make.java build     # compile and run the suite
```

Every suite runs in process - no container, browser or live network - so the build needs nothing beside JDK 25. A change to
an SPI is expected to arrive with the test-kit clause that pins the new behaviour, so every implementation
inherits it.

## Supply chain

What goes into a build is pinned, and what comes out of one can be checked:

| | Pinned or signed | Checked by |
|---|---|---|
| Java dependencies | every version and SHA-256 in `build.jenesis/pin-repository.properties`; every signing key's fingerprint beside it in `build.jenesis/signature-repository.properties` | the build, on every resolve; `-Djenesis.dependency.signature=declared` verifies each artifact's and POM's signature against the declared key |
| Artifacts | a CycloneDX SBOM in every jar the build writes; the files of a GitHub release PGP-signed (`jreleaser.yml`) | `gpg --verify` against the `.asc` beside each file |
| Build and CI | the build tool as a submodule commit; every GitHub Action by commit SHA | `git submodule status`; the workflow files |
| Image and chart | the base image by digest (`source/bundle/META-INF/build.jenesis/packaging.properties`; the images step refuses a base named by tag alone); the pushed image and chart signed by digest, keylessly, with the release workflow's identity, and the image's CycloneDX SBOM attested to the same digest | `cosign`, below |

To check a pulled image - the chart takes the same two flags:

```bash
cosign verify \
  --certificate-identity-regexp '^https://github\.com/jenesis/jenesis-repository/\.github/workflows/release\.yml@' \
  --certificate-oidc-issuer https://token.actions.githubusercontent.com \
  docker.io/<namespace>/jenesis-repository:<version>
cosign verify-attestation --type cyclonedx \
  --certificate-identity-regexp '^https://github\.com/jenesis/jenesis-repository/\.github/workflows/release\.yml@' \
  --certificate-oidc-issuer https://token.actions.githubusercontent.com \
  docker.io/<namespace>/jenesis-repository:<version>
```

The signatures are recorded in Sigstore's public transparency log, which is what lets `cosign` check them with
no key distributed beside the image.

## Continuous integration and releases

`.github/workflows/build.yml` builds and tests on push and pull request, on JDK 25, and uploads `target/` on
failure. It logs in to Docker Hub when credentials are configured, only to avoid anonymous pull rate limits
for the container-backed tests.

`.github/workflows/release.yml` is dispatched by hand from the Actions tab, so any commit is releasable: the
optional `sha` input names the commit (default: the head it runs on) and the optional `tag` input names the tag
(`vX.Y.Z`; default: the next minor of the latest tag). One run releases everything under that version: it builds and
tests the commit, pushes the image and its Helm chart to Docker Hub (and tags them `latest` unless `push_latest` is
switched off), and JReleaser then signs the release's files, cuts the GitHub release and tag, and publishes the
`jenrepo` client to Homebrew and Scoop, beside the packslip mise reads. The workflow's header lists the secrets and
variables it reads. No module is deployed to Maven Central.

## License

Apache License 2.0 - see [LICENSE](LICENSE). Copyright Rafael Winterhalter.

The console ships third-party assets under `source/ui/META-INF/resources/ui/`, which keep the terms their
own authors chose. [Pico CSS](https://picocss.com) 2.1.1 (`css/pico.min.css`) is MIT, and its notice ships
beside it in `css/pico.LICENSE.txt` because MIT asks that it accompany every copy.
[htmx](https://htmx.org) 2.0.4 (`js/htmx.min.js`) is 0BSD, which requires no notice and carries no copyright
line of its own. The [Archivo](https://github.com/Omnibus-Type/Archivo) ExtraBold face (`fonts/Archivo-ExtraBold.ttf`)
is under the SIL Open Font License 1.1, which ships beside it in `fonts/OFL.txt`.
