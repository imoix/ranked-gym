package dev.rankedgym

enum class SetKind(val strength: Boolean = true) {
    WORK,
    WARMUP(false),
    FAILURE,
    DROP(false),
    SUPERSET,
    REST_PAUSE(false),
    CLUSTER(false),
    AMRAP,
    NEGATIVE(false),
    HOLD(false),
    BACK_OFF,
    TOP,
}

enum class Arms {
    BOTH,
    ALTERNATE,
}
