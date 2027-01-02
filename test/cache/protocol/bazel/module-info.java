/**
 * Unit test for Bazel's cache protocol: the two namespaces it claims, the write policy each answers, and the
 * separation between them that keeps one hash value in both spaces from becoming one stored entry.
 *
 * @jenesis.test build.jenesis.repository.cache.protocol.bazel
 */
open module build.jenesis.repository.cache.protocol.bazel.test {
    requires build.jenesis.repository.cache.protocol;
    requires build.jenesis.repository.cache.protocol.bazel;
    requires org.junit.jupiter;
    requires org.assertj.core;
}
