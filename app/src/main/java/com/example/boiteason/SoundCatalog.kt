package com.example.boiteason

/**
 * Catalogue des sons téléchargeables dans l'appli.
 *
 * Sources : aperçus MP3 (low quality) de freesound.org, accessibles en HTTP
 * direct sans compte ni API key. Chaque son fait quelques secondes.
 * Les oeuvres restent la propriété de leurs auteurs et sont publiées sous
 * licences Creative Commons sur Freesound (attribution appréciée).
 */
object SoundCatalog {

    data class CatalogSound(val id: Long, val label: String, val url: String)

    val SOUNDS = listOf(
        CatalogSound(361549, "Applaudissements", "https://cdn.freesound.org/previews/361/361549_1431924-lq.mp3"),
        CatalogSound(204704, "Rire méchant", "https://cdn.freesound.org/previews/204/204704_875457-lq.mp3"),
        CatalogSound(825846, "Cloche de réception", "https://cdn.freesound.org/previews/825/825846_10725617-lq.mp3"),
        CatalogSound(519359, "Gong", "https://cdn.freesound.org/previews/519/519359_3797507-lq.mp3"),
        CatalogSound(591763, "Rouleau de batterie", "https://cdn.freesound.org/previews/591/591763_6270739-lq.mp3"),
        CatalogSound(721437, "Trompette (synthé)", "https://cdn.freesound.org/previews/721/721437_14554953-lq.mp3"),
        CatalogSound(849419, "Sifflet", "https://cdn.freesound.org/previews/849/849419_14702296-lq.mp3"),
        CatalogSound(261406, "Obturateur photo", "https://cdn.freesound.org/previews/261/261406_4885172-lq.mp3"),
        CatalogSound(69185, "Sonette de porte", "https://cdn.freesound.org/previews/69/69185_425517-lq.mp3"),
        CatalogSound(350875, "Pièce de monnaie", "https://cdn.freesound.org/previews/350/350875_5450487-lq.mp3"),
        CatalogSound(14407, "Carillon", "https://cdn.freesound.org/previews/14/14407_37876-lq.mp3"),
        CatalogSound(423220, "Buzzer de quiz", "https://cdn.freesound.org/previews/423/423220_2901280-lq.mp3"),
    )
}
