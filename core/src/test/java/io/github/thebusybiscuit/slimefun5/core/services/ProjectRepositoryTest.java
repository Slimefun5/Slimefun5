package io.github.thebusybiscuit.slimefun5.core.services;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import org.junit.jupiter.api.Test;

import io.github.thebusybiscuit.slimefun5.core.services.github.ProjectRepository;

class ProjectRepositoryTest {

    @Test
    void readsTheCoreRepositoryFromTheBundledManifest() {
        assertArrayEquals(new String[] { "Slimefun5", "Slimefun5" }, ProjectRepository.read().split("/"));
    }
}
