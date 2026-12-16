package com.manhnv.capstonebakerai.common.helper;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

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

    // ================= sortNameInVietnamese =================
    @Nested
    class SortNameInVietnamese {

        // UTCID01
        @Test
        void sortNameInVietnamese_sortOnName_shouldUseTheSortKeyAndKeepPageAndDirection() {
            Pageable result = VietnameseOrder.sortNameInVietnamese(PageRequest.of(2, 20, Sort.by(Sort.Direction.DESC, "name")));

            assertThat(result.getPageNumber()).isEqualTo(2);
            assertThat(result.getPageSize()).isEqualTo(20);
            assertThat(result.getSort()).containsExactly(Sort.Order.desc(VietnameseOrder.NAME_SORT_KEY));
        }

        // UTCID02
        @Test
        void sortNameInVietnamese_otherProperties_shouldStayInPlace() {
            Pageable result = VietnameseOrder.sortNameInVietnamese(
                    PageRequest.of(0, 10, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("name"))));

            assertThat(result.getSort())
                    .containsExactly(Sort.Order.desc("createdAt"), Sort.Order.asc(VietnameseOrder.NAME_SORT_KEY));
        }

        // UTCID03
        @Test
        void sortNameInVietnamese_unsorted_shouldStayUnsorted() {
            assertThat(VietnameseOrder.sortNameInVietnamese(PageRequest.of(0, 10)).getSort().isUnsorted()).isTrue();
        }
    }
}
