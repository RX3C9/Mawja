// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2025-2026 A-EDev
// Copyright (C) Mawja contributors. See NOTICE.md for original authors.

package app.mawja.android.data.recommendation

import com.google.common.truth.Truth.assertThat
import app.mawja.android.data.model.Video
import app.mawja.android.data.recommendation.eval.NeuroLearningBenchmark
import kotlinx.coroutines.runBlocking
import org.junit.Test

/** One video is one document for phrase detection, however it is opened, watched and liked (#907). */
class NeuroDocumentCountTest {
    private val video = Video("q1", "Quantum gravity explained simply", "Physics Lab", "ch-physics", "", 900, 1L, uploadDate = "")

    private suspend fun MawjaNeuroEngine.openWatchAndLike() {
        onVideoInteraction(video, InteractionType.CLICK)
        onVideoInteraction(video, InteractionType.WATCHED, 0.9f)
        onVideoInteraction(video, InteractionType.LIKED)
    }

    @Test
    fun `opening, watching and liking one video counts it once`() =
        runBlocking {
            val engine = NeuroLearningBenchmark.engine(UserBrain(idfTotalDocuments = 100))
            engine.openWatchAndLike()
            val brain = engine.getBrainSnapshot()
            engine.shutdown()

            assertThat(brain.idfTotalDocuments).isEqualTo(101)
            assertThat(brain.idfWordFrequency.values.max()).isEqualTo(1)
            assertThat(NeuroPhrases.isPhrase("quantum gravity", IdfSnapshot(brain.idfWordFrequency, brain.idfTotalDocuments))).isFalse()
        }

    @Test
    fun `watching the same video again after a restart adds no document`() =
        runBlocking {
            val first = NeuroLearningBenchmark.engine(UserBrain(idfTotalDocuments = 100))
            first.openWatchAndLike()
            val saved = first.getBrainSnapshot()
            first.shutdown()

            val second = NeuroLearningBenchmark.engine(saved)
            second.onVideoInteraction(video, InteractionType.WATCHED, 1f)
            val brain = second.getBrainSnapshot()
            second.shutdown()

            assertThat(brain.idfTotalDocuments).isEqualTo(101)
        }
}
