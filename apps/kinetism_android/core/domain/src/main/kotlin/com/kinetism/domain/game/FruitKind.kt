package com.kinetism.domain.game

/** Fruit kinds in the PNF slicing games (desktop `game::pnf::FruitKind`, same order). */
enum class FruitKind {
    APPLE,
    ORANGE,
    WATERMELON,
    LEMON,
    PLUM,
    ;

    companion object {
        val ALL: List<FruitKind> = entries
    }
}
