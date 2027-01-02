/**
 * What the Maven and OCI inspectors read for a full-text index out of the documents they already parse for a licence:
 * a POM's own description, and an image manifest's description and authors annotations. In process, with no network or
 * container.
 *
 * @jenesis.test build.jenesis.repository.compliance.oci
 */
open module build.jenesis.repository.compliance.maven.test {
    requires build.jenesis.repository.compliance.maven;
    requires build.jenesis.repository.compliance.oci;
    requires build.jenesis.repository.compliance;
    requires org.junit.jupiter;
    requires org.assertj.core;
}
