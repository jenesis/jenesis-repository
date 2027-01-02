/**
 * Gradle's HTTP build cache as its own module, so a node serves Gradle builds by carrying it and not otherwise.
 * The key is hashed into a shard and a digest, and the identity rides in Basic: the user name is the project and the
 * password the key, all that Gradle's client can be configured to send.
 */
module build.jenesis.repository.cache.protocol.gradle {
    requires build.jenesis.repository.cache.protocol;
    requires build.jenesis.repository.store;
    exports build.jenesis.repository.cache.protocol.gradle;
    provides build.jenesis.repository.cache.protocol.CacheProtocol
            with build.jenesis.repository.cache.protocol.gradle.GradleCacheProtocol;
}
