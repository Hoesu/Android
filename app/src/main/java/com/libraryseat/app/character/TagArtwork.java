package com.libraryseat.app.character;

/** 1024px 원본에서 그림 위·아래 경계와 소품을 제외한 강아지 높이(px). */
enum TagArtwork {
    SUNGLASSES(100, 942, 830),
    CLOSE_UP(12, 1016, 1000),
    WAITING(38, 906, 856),
    BOW(60, 906, 834),
    STANDING(94, 930, 808),
    CHECK_IN(102, 904, 798),
    CHECK_OUT(49, 914, 655), // 졸업모 아래 머리 시작점은 약 256px
    HOURS(59, 914, 851),
    ACTION(113, 914, 797),
    OUT(118, 914, 792),
    BACK(112, 914, 798),
    EXTEND(97, 919, 818),
    OCCUPIED(116, 914, 794),
    TAKEN(116, 914, 794),
    SUSPENDED(98, 914, 792),
    GUARD(76, 954, 757), // 교도관 모자 아래 머리 시작점은 약 197px
    ERROR(76, 914, 834),
    RELIEF(101, 905, 795),
    RAGE(26, 920, 850),
    OVERTIME(96, 904, 804);

    static final int SOURCE = 1024;
    final int top;
    final int bottom;
    final int body;

    TagArtwork(int top, int bottom, int body) {
        this.top = top;
        this.bottom = bottom;
        this.body = body;
    }

    int height() {
        return bottom - top;
    }

    float scale(int width, int available) {
        // 가장 높은 졸업모까지 들어갈 크기를 공통으로 사용한다.
        float target = Math.min(width * .8f, available * ((float) CHECK_OUT.body / CHECK_OUT.height()));
        return target / body;
    }
}
