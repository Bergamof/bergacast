package fr.bergadev.bergacast.episode;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.annotation.ReflectiveRuntimeHintsRegistrar;
import org.springframework.aot.hint.predicate.RuntimeHintsPredicates;

class EpisodeUploadFormHintsTest {

    @Test
    void registersThePartsOfTheUploadBodyForTheNativeOpenApiDocument() throws NoSuchMethodException {
        var hints = new RuntimeHints();

        new ReflectiveRuntimeHintsRegistrar().registerRuntimeHints(hints, EpisodeController.class);

        for (String part : new String[] {"metadata", "audio", "image"}) {
            assertThat(RuntimeHintsPredicates.reflection()
                            .onMethodInvocation(EpisodeUploadForm.class.getDeclaredMethod(part)))
                    .accepts(hints);
        }
    }
}
