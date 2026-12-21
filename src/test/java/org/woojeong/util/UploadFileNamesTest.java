package org.woojeong.util;

import org.junit.jupiter.api.Test;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;

import static org.assertj.core.api.Assertions.assertThat;

class UploadFileNamesTest {

    /** 맥에서 올린 것처럼 NFD로 분해된 긴 한글 파일 이름 (UTF-8로 255바이트를 넘는다). */
    static final String LONG_NFD_NAME = Normalizer.normalize(
            "2026년 우정교회 섬기는 사람들 프로필 사진 원본 고해상도 최종 수정본 진짜 최종 마지막 확인 완료본입니다.JPG",
            Normalizer.Form.NFD);

    @Test
    void 긴_NFD_이름은_255바이트를_넘는다() {
        assertThat(LONG_NFD_NAME.getBytes(StandardCharsets.UTF_8).length).isGreaterThan(255);
    }

    @Test
    void 키는_짧은_ASCII와_원래_확장자() {
        String key = UploadFileNames.newKey("images/staff", LONG_NFD_NAME);

        assertThat(key).matches("images/staff/[0-9a-f]{32}\\.jpg");
        assertThat(key.getBytes(StandardCharsets.UTF_8).length).isEqualTo(key.length());
    }

    @Test
    void 확장자가_없거나_이상하면_확장자_없이() {
        assertThat(UploadFileNames.newKey("images/files/", "README")).matches("images/files/[0-9a-f]{32}");
        assertThat(UploadFileNames.newKey("images/files", null)).matches("images/files/[0-9a-f]{32}");
        assertThat(UploadFileNames.extension("사진.제이펙")).isEmpty();
        assertThat(UploadFileNames.extension("a.b/../../etc")).isEmpty();
        assertThat(UploadFileNames.extension("archive.tar.GZ")).isEqualTo("gz");
        assertThat(UploadFileNames.extension("dot.")).isEmpty();
    }

    @Test
    void 표시_이름은_NFC로_정규화하고_경로를_뗀다() {
        String nfd = Normalizer.normalize("주보.pdf", Normalizer.Form.NFD);
        assertThat(UploadFileNames.displayName(nfd)).isEqualTo("주보.pdf");
        assertThat(UploadFileNames.displayName("C:\\Users\\me\\주보.pdf")).isEqualTo("주보.pdf");
        assertThat(UploadFileNames.displayName(null)).isEqualTo("file");
        assertThat(UploadFileNames.displayName("  ")).isEqualTo("file");
    }

    @Test
    void Content_Disposition은_filename_별표_UTF8_형식() throws Exception {
        String cd = UploadFileNames.contentDisposition(Normalizer.normalize("3월 \"주보\".pdf", Normalizer.Form.NFD));

        assertThat(cd).startsWith("inline; filename=\"");
        assertThat(cd).contains("filename*=UTF-8''");
        // ASCII 대체 이름에는 따옴표·한글이 들어가지 않는다
        String fallback = cd.substring(cd.indexOf("filename=\"") + 10, cd.indexOf("\";"));
        assertThat(fallback).matches("[\\x20-\\x7e&&[^\"\\\\]]+").endsWith(".pdf");
        // filename* 은 퍼센트 인코딩된 NFC 원래 이름으로 되돌아온다
        String encoded = cd.substring(cd.indexOf("UTF-8''") + 7);
        assertThat(encoded).matches("[A-Za-z0-9!#$&+\\-.^_`|~%]+");
        assertThat(URLDecoder.decode(encoded.replace("+", "%2B"), "UTF-8")).isEqualTo("3월 \"주보\".pdf");
    }

    @Test
    void 헤더값은_ASCII만() {
        String cd = UploadFileNames.contentDisposition(LONG_NFD_NAME);
        assertThat(cd.chars().allMatch(c -> c >= 0x20 && c < 0x7f)).isTrue();
    }
}
