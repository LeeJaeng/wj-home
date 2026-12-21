package org.woojeong.util;
import com.amazonaws.SdkClientException;
import com.amazonaws.services.s3.AmazonS3Client;
import com.amazonaws.services.s3.model.CannedAccessControlList;
import com.amazonaws.services.s3.model.DeleteObjectRequest;
import com.amazonaws.services.s3.model.ObjectMetadata;
import com.amazonaws.services.s3.model.PutObjectRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;


@Slf4j
@RequiredArgsConstructor
@Component
public class S3Uploader {

    private final AmazonS3Client amazonS3Client;

    @Value("${cloud.aws.s3.bucket}")
    public String bucket;  // S3 버킷 이름

    public String upload(MultipartFile multipartFile, String key) throws IOException {
        return upload(multipartFile, key, null);
    }

    /**
     * MultipartFile을 짧은 ASCII 이름의 임시 파일로 옮긴 뒤 S3에 올린다.
     * contentDisposition 이 있으면 S3 객체 메타데이터로 저장해, 내려받을 때 원래 이름이 보이게 한다.
     */
    public String upload(MultipartFile multipartFile, String key, String contentDisposition) throws IOException {
        File uploadFile = convert(multipartFile, key);
        try {
            ObjectMetadata metadata = new ObjectMetadata();
            if (multipartFile.getContentType() != null && !multipartFile.getContentType().isEmpty()) {
                metadata.setContentType(multipartFile.getContentType());
            }
            if (contentDisposition != null) {
                metadata.setContentDisposition(contentDisposition);
            }
            return putS3(uploadFile, key, metadata);
        } finally {
            removeNewFile(uploadFile);
        }
    }

    // S3로 파일 업로드하기 (호출한 쪽에서 만든 파일; 올린 뒤 지운다)
    public String upload(File uploadFile, String key) {
        try {
            return putS3(uploadFile, key, null);
        } finally {
            removeNewFile(uploadFile);
        }
    }

    // S3로 업로드
    private String putS3(File uploadFile, String key, ObjectMetadata metadata) {
        PutObjectRequest request = new PutObjectRequest(bucket, key, uploadFile)
                .withCannedAcl(CannedAccessControlList.PublicRead);
        if (metadata != null) {
            request.setMetadata(metadata);
        }
        try {
            amazonS3Client.putObject(request);
        } catch (SdkClientException e) {
            log.error("S3 업로드 실패: key={}, size={}", key, uploadFile.length(), e);
            throw e;
        }
        return amazonS3Client.getUrl(bucket, key).toString();
    }

    public void delete(String key) {
        try {
            amazonS3Client.deleteObject(new DeleteObjectRequest(this.bucket, key));
            log.info("[{}] deletion complete", key);
        } catch (SdkClientException e) {
            log.error("S3 삭제 실패: key={}", key, e);
        }
    }

    // 로컬 임시 파일 지우기
    private void removeNewFile(File targetFile) {
        if (targetFile == null || !targetFile.exists()) {
            return;
        }
        if (!targetFile.delete()) {
            log.warn("임시 파일 삭제 실패: {}", targetFile.getAbsolutePath());
        }
    }

    /**
     * 임시 파일 이름에는 원래 파일 이름을 쓰지 않는다.
     * (맥 NFD 한글 이름은 UTF-8로 255바이트를 넘어 "File name too long"이 난다.)
     */
    File convert(MultipartFile file, String key) throws IOException {
        String ext = UploadFileNames.extension(UploadFileNames.lastSegment(key));
        Path tmp = Files.createTempFile("wj-upload-", ext.isEmpty() ? null : "." + ext);
        try (InputStream in = file.getInputStream()) {
            Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            Files.deleteIfExists(tmp);
            throw e;
        }
        return tmp.toFile();
    }
}
