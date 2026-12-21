package org.woojeong.util;

import com.amazonaws.services.s3.AmazonS3Client;
import com.amazonaws.services.s3.model.PutObjectRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;

import java.io.File;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 운영 S3 없이 AmazonS3Client를 가짜로 두고 업로드 요청 내용만 확인한다. */
class S3UploaderTest {

    AmazonS3Client s3;
    S3Uploader uploader;
    List<String> seenTempNames = new ArrayList<>();
    List<byte[]> seenContents = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        s3 = mock(AmazonS3Client.class);
        uploader = new S3Uploader(s3);
        uploader.bucket = "test-bucket";
        when(s3.putObject(any(PutObjectRequest.class))).thenAnswer(inv -> {
            PutObjectRequest req = inv.getArgument(0);
            seenTempNames.add(req.getFile().getName());
            seenContents.add(Files.readAllBytes(req.getFile().toPath()));
            return null;
        });
        when(s3.getUrl(eq("test-bucket"), anyString())).thenAnswer(inv ->
                new URL("https://test-bucket.s3.amazonaws.com/" + inv.getArgument(1)));
    }

    @Test
    void 긴_NFD_이름도_임시파일은_짧은_ASCII_이름으로_올라간다() throws Exception {
        String original = UploadFileNamesTest.LONG_NFD_NAME;
        MockMultipartFile file = new MockMultipartFile("photo", original, "image/jpeg", new byte[]{1, 2, 3});
        String key = UploadFileNames.newKey("images/staff", original);

        String url = uploader.upload(file, key);

        assertThat(url).isEqualTo("https://test-bucket.s3.amazonaws.com/" + key);
        assertThat(url.length()).isLessThan(120);
        assertThat(seenTempNames).hasSize(1);
        String tempName = seenTempNames.get(0);
        assertThat(tempName).startsWith("wj-upload-").endsWith(".jpg");
        assertThat(tempName.getBytes(StandardCharsets.UTF_8).length).isEqualTo(tempName.length()).isLessThan(80);
        assertThat(seenContents.get(0)).containsExactly(1, 2, 3);

        ArgumentCaptor<PutObjectRequest> captor = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(s3).putObject(captor.capture());
        PutObjectRequest req = captor.getValue();
        assertThat(req.getKey()).isEqualTo(key);
        assertThat(req.getMetadata().getContentType()).isEqualTo("image/jpeg");
        assertThat(req.getMetadata().getContentDisposition()).isNull();
        // 올린 뒤 임시 파일은 지운다
        assertThat(req.getFile()).doesNotExist();
    }

    @Test
    void Content_Disposition을_메타데이터로_넘긴다() throws Exception {
        MockMultipartFile file = new MockMultipartFile("files", "주보.pdf", "application/pdf", new byte[]{9});
        String cd = UploadFileNames.contentDisposition("주보.pdf");

        uploader.upload(file, "images/files/abc.pdf", cd);

        ArgumentCaptor<PutObjectRequest> captor = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(s3).putObject(captor.capture());
        assertThat(captor.getValue().getMetadata().getContentDisposition()).isEqualTo(cd);
    }

    @Test
    void S3_실패여도_임시파일은_지운다() throws Exception {
        when(s3.putObject(any(PutObjectRequest.class))).thenAnswer(inv -> {
            PutObjectRequest req = inv.getArgument(0);
            seenTempNames.add(req.getFile().getAbsolutePath());
            throw new com.amazonaws.SdkClientException("boom");
        });
        MockMultipartFile file = new MockMultipartFile("file", "a.png", "image/png", new byte[]{1});

        try {
            uploader.upload(file, "images/banner/x.png");
        } catch (com.amazonaws.SdkClientException expected) {
            // 예상
        }
        assertThat(new File(seenTempNames.get(0))).doesNotExist();
    }
}
