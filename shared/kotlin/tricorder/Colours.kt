package tricorder

/** The panels of the four eras of LCARS, as both apps show them together: orange, lilac, blue, sand, red, light blue, yellow. */
val PANELS: Map<Era, LongArray> = mapOf(
    Era.TNG to longArrayOf(0xFFFF9900, 0xFFCC99CC, 0xFF9999FF, 0xFFFFCC99, 0xFFCC6666, 0xFF99CCFF, 0xFFFFCC66),
    Era.DS9 to longArrayOf(0xFFD9A441, 0xFF7FA69B, 0xFF8FB8C9, 0xFFE9DDBB, 0xFFC46A3C, 0xFF8FB8C9, 0xFFE8BD63),
    Era.VOY to longArrayOf(0xFFF1B65A, 0xFFB9A3E3, 0xFF7E9DF0, 0xFFDCE4FF, 0xFFD0706A, 0xFF6FC3D8, 0xFFAEC3FF),
    Era.FILM to longArrayOf(0xFF5C93C4, 0xFF9DBAD1, 0xFF6F95BD, 0xFFD5E6F2, 0xFFC4574F, 0xFFB7C8D6, 0xFF9CD0F5))
