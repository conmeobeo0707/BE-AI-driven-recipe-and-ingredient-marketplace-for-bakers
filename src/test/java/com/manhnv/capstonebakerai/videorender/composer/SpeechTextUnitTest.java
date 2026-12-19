package com.manhnv.capstonebakerai.videorender.composer;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class SpeechTextUnitTest {

    // UTCID01
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            Nướng ở 180°C.                  | Nướng ở 180 độ C.
            Nướng ở 170-180 ° c trong lò    | Nướng ở 170 đến 180 độ C trong lò
            Nướng 160°C - 180°C             | Nướng 160 độ C đến 180 độ C
            Cho 450g bột, 1,5 kg đường      | Cho 450 gam bột, 1,5 ki lô gam đường
            Thêm 200ml sữa và 2 tbsp dầu    | Thêm 200 mi li lít sữa và 2 muỗng canh dầu
            Thêm 1/2 muỗng muối             | Thêm một phần hai muỗng muối
            Thêm 1 1/2 chén, 1½ chén, ½ chén | Thêm một và một phần hai chén, một và một phần hai chén, một phần hai chén
            Cho 1/2 kg bột                  | Cho một phần hai ki lô gam bột
            Ủ 10-15 phút, nở 50%            | Ủ 10 đến 15 phút, nở 50 phần trăm
            """)
    void normalize_shorthand_shouldReadAsSpoken(String text, String spoken) {
        assertThat(SpeechText.normalize(text)).isEqualTo(spoken);
    }

    // UTCID02
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            Bước 1, cho 4 gói men vào 2 lớp bánh.
            Chia bột làm 4 lần - trộn nhẹ tay.
            Công thức ngày 20/10/2026.
            """)
    void normalize_ordinaryText_shouldStayTheSame(String text) {
        assertThat(SpeechText.normalize(text)).isEqualTo(text);
    }
}
