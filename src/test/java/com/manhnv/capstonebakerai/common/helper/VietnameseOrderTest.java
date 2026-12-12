package com.manhnv.capstonebakerai.common.helper;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

// The cases a teammate reported on the catalog page, sorted the way a Vietnamese reader expects.
class VietnameseOrderTest {

    private static List<String> sorted(String... names) {
        List<String> list = new ArrayList<>(List.of(names));
        list.sort(VietnameseOrder.NAME);
        return list;
    }

    // UTCID01
    @Test
    void dStroke_shouldComeRightAfterDAndBeforeE() {
        assertThat(sorted("Yến mạch", "Đường", "Eclair", "Dâu tây", "Đậu đỏ"))
                .containsExactly("Dâu tây", "Đậu đỏ", "Đường", "Eclair", "Yến mạch");
    }

    // UTCID02
    @Test
    void accentedCapital_shouldStayWithItsLetterNotAfterZ() {
        assertThat(sorted("Yến mạch", "Ớt chuông", "Oliu", "Ốc quế", "Phô mai"))
                .containsExactly("Oliu", "Ốc quế", "Ớt chuông", "Phô mai", "Yến mạch");
    }

    // UTCID03
    @Test
    void lowerCaseName_shouldSortWithUpperCaseNames() {
        assertThat(sorted("Vani", "bơ tan chảy", "mirin", "Muối", "Bánh"))
                .containsExactly("Bánh", "bơ tan chảy", "mirin", "Muối", "Vani");
    }

    // UTCID04
    @Test
    void vowelsWithMarks_shouldFollowTheVietnameseAlphabet() {
        // a < ă < â, o < ô < ơ; a tone mark only matters when the letters are otherwise equal.
        assertThat(sorted("Bơ lạt", "Bột bắp", "Chuối", "Chanh dây", "Chà bông", "Âm", "Ăn", "An"))
                .containsExactly("An", "Ăn", "Âm", "Bột bắp", "Bơ lạt", "Chà bông", "Chanh dây", "Chuối");
    }

    // UTCID05
    @Test
    void sameNameInDifferentCase_shouldBeNeighboursInAFixedOrder() {
        assertThat(sorted("Sữa", "Bánh", "sữa", "bánh")).containsExactly("bánh", "Bánh", "sữa", "Sữa");
    }
}
