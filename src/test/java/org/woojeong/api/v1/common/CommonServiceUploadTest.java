package org.woojeong.api.v1.common;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;
import org.woojeong.util.S3Uploader;

import java.text.Normalizer;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 섬기는 사람들·배너·부서 이미지의 S3 키가 원래 이름 대신 짧은 ASCII 이름인지 확인한다. */
class CommonServiceUploadTest {

    static final String LONG_NFD_NAME = Normalizer.normalize(
            "2026년 우정교회 섬기는 사람들 프로필 사진 원본 고해상도 최종 수정본 진짜 최종 마지막 확인 완료본입니다.JPG",
            Normalizer.Form.NFD);

    CommonDao dao;
    S3Uploader s3Uploader;
    CommonService service;
    MockMultipartFile photo = new MockMultipartFile("photo", LONG_NFD_NAME, "image/jpeg", new byte[]{1});

    @BeforeEach
    void setUp() throws Exception {
        dao = mock(CommonDao.class);
        s3Uploader = mock(S3Uploader.class);
        service = new CommonService(dao, s3Uploader);
        when(s3Uploader.upload(any(org.springframework.web.multipart.MultipartFile.class), anyString()))
                .thenAnswer(inv -> "https://bucket.s3.amazonaws.com/" + inv.getArgument(1));
    }

    private String uploadedKey() throws Exception {
        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        verify(s3Uploader).upload(eq(photo), key.capture());
        return key.getValue();
    }

    @Test
    void 섬기는_사람들_등록() throws Exception {
        Map<String, Object> params = new HashMap<>();
        service.insertStaff(params, photo);

        assertThat(uploadedKey()).matches("images/staff/[0-9a-f]{32}\\.jpg");
        assertThat((String) params.get("photo_url")).matches("https://bucket\\.s3\\.amazonaws\\.com/images/staff/[0-9a-f]{32}\\.jpg");
        verify(dao).insertStaff(params);
    }

    @Test
    void 섬기는_사람들_수정() throws Exception {
        Map<String, Object> params = new HashMap<>();
        service.updateStaff(params, photo);
        assertThat(uploadedKey()).matches("images/staff/[0-9a-f]{32}\\.jpg");
    }

    @Test
    void 배너() throws Exception {
        service.uploadBanner(photo);
        assertThat(uploadedKey()).matches("images/banner/[0-9a-f]{32}\\.jpg");
        verify(dao).insertBanner(anyMap());
    }

    @Test
    void 부서_이미지() throws Exception {
        Map<String, Object> result = service.uploadDepartmentImage("youth", photo, 0);
        assertThat(uploadedKey()).matches("images/department/[0-9a-f]{32}\\.jpg");
        assertThat(((String) result.get("url")).length()).isLessThan(120);
    }
}
