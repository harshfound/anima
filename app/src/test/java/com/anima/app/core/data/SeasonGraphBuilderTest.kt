package com.anima.app.core.data

import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.AnimeRelation
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.RelationType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeasonGraphBuilderTest {

    @Test
    fun buildsChronologicalMainStoryChainAcrossMultiHopRelations() {
        val s1 = AnimeMeta(
            id = "anilist:1",
            ids = CanonicalIds(primary = "anilist:1", anilist = 1),
            title = "Series Season 1",
            format = AnimeFormat.TV,
            year = 2020,
            relations = listOf(
                AnimeRelation("anilist:2", CanonicalIds("anilist:2", anilist = 2), RelationType.SEQUEL, "Series Season 2", AnimeFormat.TV, year = 2021),
                AnimeRelation("anilist:90", CanonicalIds("anilist:90", anilist = 90), RelationType.SIDE_STORY, "OVA Recap", AnimeFormat.OVA, year = 2021),
                AnimeRelation("anilist:91", CanonicalIds("anilist:91", anilist = 91), RelationType.ADAPTATION, "Source Adaptation", AnimeFormat.SPECIAL),
            ),
        )
        val s2 = AnimeMeta(
            id = "anilist:2",
            ids = CanonicalIds(primary = "anilist:2", anilist = 2),
            title = "Series Season 2",
            format = AnimeFormat.TV,
            year = 2021,
            relations = listOf(
                AnimeRelation("anilist:1", CanonicalIds("anilist:1", anilist = 1), RelationType.PREQUEL, "Series Season 1", AnimeFormat.TV, year = 2020),
                AnimeRelation("anilist:3", CanonicalIds("anilist:3", anilist = 3), RelationType.SEQUEL, "Series: The Movie", AnimeFormat.MOVIE, year = 2022),
            ),
        )
        val movie = AnimeMeta(
            id = "anilist:3",
            ids = CanonicalIds(primary = "anilist:3", anilist = 3),
            title = "Series: The Movie",
            format = AnimeFormat.MOVIE,
            year = 2022,
            relations = listOf(
                AnimeRelation("anilist:2", CanonicalIds("anilist:2", anilist = 2), RelationType.PREQUEL, "Series Season 2", AnimeFormat.TV, year = 2021),
                AnimeRelation("anilist:4", CanonicalIds("anilist:4", anilist = 4), RelationType.SEQUEL, "Series Season 3", AnimeFormat.ONA, year = 2024),
            ),
        )

        val chain = SeasonGraphBuilder.buildChain(
            rootMeta = s2,
            extraMetasById = mapOf(
                "anilist:1" to s1,
                "anilist:3" to movie,
            ),
        )

        assertEquals(listOf("anilist:1", "anilist:2", "anilist:3", "anilist:4"), chain.map { it.animeId })
        assertEquals(listOf("Season 1", "Season 2", "Movie", "Season 3"), chain.map { it.seasonLabel })
        assertTrue(chain[1].isCurrent)
        assertTrue(chain.none { it.format == AnimeFormat.OVA || it.format == AnimeFormat.SPECIAL })
    }

    @Test
    fun handlesCyclesAndSelfLoopsWithoutHanging() {
        val nodeA = AnimeMeta(
            id = "anilist:10",
            ids = CanonicalIds(primary = "anilist:10", anilist = 10),
            title = "Cyclic A",
            format = AnimeFormat.TV,
            year = 2022,
            relations = listOf(
                AnimeRelation("anilist:10", CanonicalIds("anilist:10", anilist = 10), RelationType.PREQUEL, "Cyclic A", AnimeFormat.TV, year = 2022),
                AnimeRelation("anilist:11", CanonicalIds("anilist:11", anilist = 11), RelationType.SEQUEL, "Cyclic B", AnimeFormat.TV, year = 2023),
            ),
        )
        val nodeB = AnimeMeta(
            id = "anilist:11",
            ids = CanonicalIds(primary = "anilist:11", anilist = 11),
            title = "Cyclic B",
            format = AnimeFormat.TV,
            year = 2023,
            relations = listOf(
                // Intentional corrupt inverse/cyclic edge back and forth
                AnimeRelation("anilist:10", CanonicalIds("anilist:10", anilist = 10), RelationType.SEQUEL, "Cyclic A", AnimeFormat.TV, year = 2022),
                AnimeRelation("anilist:10", CanonicalIds("anilist:10", anilist = 10), RelationType.PREQUEL, "Cyclic A", AnimeFormat.TV, year = 2022),
            ),
        )

        val chain = SeasonGraphBuilder.buildChain(
            rootMeta = nodeA,
            extraMetasById = mapOf("anilist:11" to nodeB),
        )

        assertEquals(2, chain.size)
        assertEquals(listOf("anilist:10", "anilist:11"), chain.map { it.animeId })
        assertEquals(listOf("Season 1", "Season 2"), chain.map { it.seasonLabel })
    }

    @Test
    fun excludesNonMainStoryFormats() {
        val root = AnimeMeta(
            id = "anilist:50",
            ids = CanonicalIds(primary = "anilist:50", anilist = 50),
            title = "Main Show",
            format = AnimeFormat.TV,
            year = 2023,
            relations = listOf(
                AnimeRelation("anilist:51", CanonicalIds("anilist:51", anilist = 51), RelationType.SEQUEL, "Music Video", AnimeFormat.MUSIC),
                AnimeRelation("anilist:52", CanonicalIds("anilist:52", anilist = 52), RelationType.SEQUEL, "Special", AnimeFormat.SPECIAL),
            ),
        )
        val chain = SeasonGraphBuilder.buildChain(root)
        assertTrue(chain.isEmpty())
    }
}
