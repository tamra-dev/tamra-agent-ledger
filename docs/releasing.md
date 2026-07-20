# Releasing Tamra to Maven Central

Tamra publishes to Maven Central via the [Sonatype Central Portal](https://central.sonatype.com)
under the `dev.tamra` namespace. This is a one-time-setup, then repeatable, process. The build
is already wired (see the `release` profile in the parent `pom.xml`); the steps below are the
human prerequisites and the release command.

## One-time setup (human)

1. **Own the domain.** Register `tamra.dev` (the `dev.tamra` groupId reverse-maps to it).
2. **Verify the namespace.** In the Central Portal, add the `dev.tamra` namespace; it issues a
   DNS TXT record — add it to `tamra.dev`'s DNS and confirm verification.
3. **Generate a publishing token** in the Central Portal (user token: a username + password
   pair for `settings.xml`).
4. **Create a GPG key** and publish it to a keyserver:
   ```sh
   gpg --gen-key
   # Use hkps:// (HTTPS/443) — plain keyserver hostnames use HKP port 11371, which is
   # firewalled in many networks. Publish to both so consumers can fetch your public key:
   gpg --keyserver hkps://keys.openpgp.org      --send-keys <YOUR_KEY_ID>
   gpg --keyserver hkps://keyserver.ubuntu.com  --send-keys <YOUR_KEY_ID>
   ```
5. **Configure `~/.m2/settings.xml`** with the token and the GPG passphrase:
   ```xml
   <settings>
     <servers>
       <server>
         <id>central</id>
         <username>${CENTRAL_TOKEN_USERNAME}</username>
         <password>${CENTRAL_TOKEN_PASSWORD}</password>
       </server>
     </servers>
     <profiles>
       <profile>
         <id>gpg</id>
         <properties>
           <gpg.passphrase>${GPG_PASSPHRASE}</gpg.passphrase>
         </properties>
       </profile>
     </profiles>
     <activeProfiles><activeProfile>gpg</activeProfile></activeProfiles>
   </settings>
   ```

## Cutting a release

1. Set the version (from `0.1.0-SNAPSHOT` to `0.1.0`) across modules:
   ```sh
   mvn versions:set -DnewVersion=0.1.0 -DgenerateBackupPoms=false
   ```
2. Full green build (Docker running for Testcontainers):
   ```sh
   mvn verify
   ```
3. Publish the three **library** modules (the example app and the CLI are intentionally
   excluded — the CLI ships as a signed uber-jar on the GitHub Release, not to Central):
   ```sh
   mvn -Prelease -pl tamra-core,tamra-store,tamra-spring-boot-starter deploy
   ```
   Each module publishes a *flattened*, self-contained pom (flatten-maven-plugin, `oss` mode):
   the inherited url/license/scm/developers and the BOM-managed dependency versions are inlined
   and the `<parent>` reference is dropped, so Central validates each artifact without the
   aggregator parent pom. This signs the artifacts, attaches sources + javadoc jars, and uploads
   a *staged* deployment (autoPublish is off).
4. Review the staged deployment in the Central Portal, then **Publish**.
5. Tag and bump:
   ```sh
   git tag v0.1.0 && git push origin v0.1.0
   mvn versions:set -DnewVersion=0.2.0-SNAPSHOT -DgenerateBackupPoms=false
   ```

## Notes

- License headers are enforced on every build (`license-maven-plugin` `check` binds to `verify`);
  run `mvn license:format` to add the header to new files.
- Never commit the GPG private key or the Central token — they live only in `~/.m2/settings.xml`
  and your GPG keyring (CLAUDE.md invariant 7 in spirit).
