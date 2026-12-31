package com.bydmate.app.voice

/** "City stores" is City Stars: places people here drive to, by their sound. Only names, never where they
 *  are: the map looks that up. Pure. */
internal object PlaceNames {
    private const val MIN_SOUNDS = 5
    private const val LONG_NAME = 6

    private val EGYPT = listOf(
        "City Stars", "Cairo Festival City", "Mall of Egypt", "Mall of Arabia", "City Centre Almaza", "City Centre Maadi",
        "Point 90 Mall", "Downtown Katameya", "Dandy Mall", "Arkan Plaza", "Open Air Mall", "Capital Business Park",
        "Cairo Airport", "Sphinx Airport", "Smart Village", "Nasr City", "New Cairo", "Fifth Settlement", "Heliopolis",
        "Sheikh Zayed", "6th of October", "New Administrative Capital", "Madinaty", "El Rehab", "El Shorouk", "Maadi",
        "Zamalek", "Mohandessin", "Tahrir Square", "Khan el Khalili", "Alexandria", "Ain Sokhna", "Sharm el Sheikh",
        "Hurghada", "Port Said", "Ismailia", "Mansoura", "Mokattam", "Garden City", "American University in Cairo",
        "سيتي ستارز", "كايرو فستيفال سيتي", "مول مصر", "مول العرب", "سيتي سنتر الماظة", "سيتي سنتر المعادي",
        "داون تاون القطامية", "داندي مول", "أركان بلازا", "مطار القاهرة", "مطار سفنكس", "القرية الذكية", "مدينة نصر",
        "القاهرة الجديدة", "التجمع الخامس", "مصر الجديدة", "الشيخ زايد", "العاصمة الإدارية", "مدينتي", "الرحاب", "الشروق",
        "المعادي", "الزمالك", "المهندسين", "ميدان التحرير", "خان الخليلي", "الإسكندرية", "العين السخنة", "شرم الشيخ",
        "الغردقة", "بورسعيد", "الإسماعيلية", "المنصورة", "المقطم", "الساحل الشمالي",
    )

    /** The one of [own] places that [heard] means, or null. */
    fun ownPlace(heard: String, own: List<String>): String? = nearest(heard, own)

    /** [heard] as the well-known place it sounds like, or unchanged. */
    fun known(heard: String): String = nearest(heard, EGYPT) ?: heard

    private fun nearest(heard: String, names: List<String>): String? {
        val plain = MeaningText.normalize(heard)
        names.firstOrNull { MeaningText.normalize(it) == plain }?.let { return it }
        val key = key(heard)
        if (key.length < MIN_SOUNDS) return null
        val same = names.filter { key(it) == key }.distinct()
        // "T te stores": one sound off in a long name still names one place.
        if (same.isEmpty() && key.length >= LONG_NAME) {
            // In one alphabet: the list has many places twice.
            return names.filter { isArabic(it) == isArabic(heard) && key(it).length >= LONG_NAME && SoundKey.distance(key(it), key) == 1 }
                .distinct().singleOrNull()
        }
        return same.singleOrNull()
    }

    private fun isArabic(name: String): Boolean = name.any { it in 'ء'..'ي' }

    private fun key(name: String): String = MeaningText.normalize(name).split(' ').joinToString("", transform = SoundKey::of)
}
