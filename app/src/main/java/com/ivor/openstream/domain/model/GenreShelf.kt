package com.ivor.openstream.domain.model

import androidx.annotation.StringRes
import com.ivor.openstream.R

/** A smaller corner of a genre, such as the haunted houses in horror. */
data class GenreShelf(
    @StringRes val labelRes: Int,
    /** TMDB genre ids. Null leaves films, or series, out; empty takes them from every genre. */
    val movieGenres: String?,
    val tvGenres: String?,
    /** TMDB keyword ids: `|` between them means any will do. */
    val keywords: String?,
    val filters: Map<String, String> = emptyMap(),
    /** How many people must have rated a film for it to be shown; series need fewer. */
    val votes: Int = 100
)

/** The shelves on a genre's page, in order. Each was checked against TMDB to hold a good number of titles. */
val BrowseGenre.shelves: List<GenreShelf>
    get() = when (this) {
        BrowseGenre.ANIME -> listOf(
            GenreShelf(R.string.shelf_isekai, movieGenres = "16", tvGenres = "16", keywords = "237451", filters = JAPANESE),
            GenreShelf(R.string.shelf_shounen, movieGenres = "16", tvGenres = "16", keywords = "207826", filters = JAPANESE),
            GenreShelf(R.string.shelf_slice, movieGenres = "16", tvGenres = "16", keywords = "9914", filters = JAPANESE)
        )
        BrowseGenre.ACTION -> listOf(
            GenreShelf(R.string.shelf_heroes, movieGenres = "28", tvGenres = "10759", keywords = "9715"),
            GenreShelf(R.string.shelf_martial, movieGenres = "28", tvGenres = "10759", keywords = "779"),
            GenreShelf(R.string.shelf_spies, movieGenres = "28", tvGenres = "10759", keywords = "470")
        )
        BrowseGenre.COMEDY -> listOf(
            GenreShelf(R.string.shelf_romcom, movieGenres = "35,10749", tvGenres = null, keywords = null),
            GenreShelf(R.string.shelf_sitcom, movieGenres = null, tvGenres = "35", keywords = "193171"),
            GenreShelf(R.string.shelf_dark_comedy, movieGenres = "35", tvGenres = "35", keywords = "10123")
        )
        BrowseGenre.DRAMA -> listOf(
            GenreShelf(R.string.shelf_true, movieGenres = "18", tvGenres = "18", keywords = "9672"),
            GenreShelf(R.string.shelf_growing, movieGenres = "18", tvGenres = "18", keywords = "10683"),
            GenreShelf(R.string.shelf_court, movieGenres = "18", tvGenres = "18", keywords = "33519|214780|222517")
        )
        BrowseGenre.SCI_FI -> listOf(
            GenreShelf(R.string.shelf_time, movieGenres = "878", tvGenres = "10765", keywords = "4379"),
            GenreShelf(R.string.shelf_space, movieGenres = "878", tvGenres = "10765", keywords = "161176|3801|252634"),
            GenreShelf(R.string.shelf_dystopia, movieGenres = "878", tvGenres = "10765", keywords = "4565"),
            GenreShelf(R.string.shelf_magic, movieGenres = "14", tvGenres = "10765", keywords = "2343")
        )
        BrowseGenre.ROMANCE -> listOf(
            GenreShelf(R.string.shelf_romcom, movieGenres = "35,10749", tvGenres = null, keywords = null),
            GenreShelf(R.string.shelf_enemies, movieGenres = "10749", tvGenres = "", keywords = "282986|282988"),
            GenreShelf(R.string.shelf_period, movieGenres = "10749", tvGenres = null, keywords = "15060")
        )
        BrowseGenre.HORROR -> listOf(
            GenreShelf(R.string.shelf_slasher, movieGenres = "27", tvGenres = null, keywords = "12339"),
            GenreShelf(R.string.shelf_haunted, movieGenres = "27", tvGenres = null, keywords = "3358"),
            GenreShelf(R.string.shelf_not_gory, movieGenres = "27", tvGenres = null, keywords = null, filters = MILD)
        )
        BrowseGenre.MYSTERY -> listOf(
            GenreShelf(R.string.shelf_whodunit, movieGenres = "9648", tvGenres = "9648", keywords = "12570"),
            GenreShelf(R.string.shelf_detectives, movieGenres = "9648", tvGenres = "9648", keywords = "703"),
            GenreShelf(R.string.shelf_missing, movieGenres = "9648", tvGenres = "9648", keywords = "156091")
        )
        BrowseGenre.CRIME -> listOf(
            GenreShelf(R.string.shelf_heist, movieGenres = "80", tvGenres = "80", keywords = "10051"),
            GenreShelf(R.string.shelf_true_crime, movieGenres = "80", tvGenres = "80", keywords = "9672|33722"),
            GenreShelf(R.string.shelf_gangster, movieGenres = "80", tvGenres = "80", keywords = "10391|3149")
        )
        BrowseGenre.THRILLER -> listOf(
            GenreShelf(R.string.shelf_mind, movieGenres = "53", tvGenres = null, keywords = "12565"),
            GenreShelf(R.string.shelf_survival, movieGenres = "53", tvGenres = null, keywords = "10349"),
            GenreShelf(R.string.shelf_conspiracy, movieGenres = "53", tvGenres = null, keywords = "10410")
        )
        BrowseGenre.ANIMATION -> listOf(
            GenreShelf(R.string.shelf_grown_ups, movieGenres = "16", tvGenres = "16", keywords = "161919"),
            GenreShelf(R.string.shelf_stop_motion, movieGenres = "16", tvGenres = "16", keywords = "10121"),
            GenreShelf(R.string.shelf_talking, movieGenres = "16", tvGenres = "16", keywords = "267848|11477")
        )
        BrowseGenre.FAMILY -> listOf(
            GenreShelf(R.string.shelf_christmas, movieGenres = "10751", tvGenres = "10751", keywords = "207317"),
            GenreShelf(R.string.shelf_dogs, movieGenres = "10751", tvGenres = "10751", keywords = "15162"),
            GenreShelf(R.string.shelf_fairy, movieGenres = "10751", tvGenres = "10751", keywords = "3205")
        )
        BrowseGenre.DOCUMENTARY -> listOf(
            GenreShelf(R.string.shelf_nature, movieGenres = "99", tvGenres = "99", keywords = "221355|18330|9902", votes = 20),
            GenreShelf(R.string.shelf_true_crime, movieGenres = "99", tvGenres = "99", keywords = "33722", votes = 20),
            GenreShelf(R.string.shelf_music, movieGenres = "99", tvGenres = "99", keywords = "246377|6029", votes = 20)
        )
    }

private val JAPANESE = mapOf("with_original_language" to "ja")

/** Nothing above PG-13, nothing tagged as gory or as a slasher, and no cartoons with a ghost in them. */
private val MILD = mapOf("certification_country" to "US", "certification.lte" to "PG-13", "without_keywords" to "10292|12339", "without_genres" to "16")
