package org.mpashka.vocabulary.importer.dump;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DumpReleaseTest {

    @Test
    void baseOfCurrentSchemaFitsPatch() {
        assertThat(DumpRelease.isBaseSchemaCurrent("1")).isTrue();
    }

    @Test
    void baseOfOtherSchemaDoesNotFitPatch() {
        assertThat(DumpRelease.isBaseSchemaCurrent("2")).isFalse();
    }

    @Test
    void baseWithoutMetaDoesNotFitPatch() {
        assertThat(DumpRelease.isBaseSchemaCurrent(null)).isFalse();
    }

    @Test
    void patchSmallerThanHalfOfFullIsPublished() {
        assertThat(DumpRelease.isPatchWorthPublishing(4_000_000, 8_825_018)).isTrue();
    }

    @Test
    void patchOfExactlyHalfOfFullIsPublished() {
        assertThat(DumpRelease.isPatchWorthPublishing(500, 1000)).isTrue();
    }

    @Test
    void patchLargerThanHalfOfFullIsNotPublished() {
        assertThat(DumpRelease.isPatchWorthPublishing(501, 1000)).isFalse();
    }
}
