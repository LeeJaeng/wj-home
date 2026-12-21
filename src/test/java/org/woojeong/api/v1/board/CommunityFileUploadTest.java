package org.woojeong.api.v1.board;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import org.woojeong.util.S3Uploader;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 게시판 첨부: S3 키는 짧은 ASCII, 원래 이름은 origin_file_name 과 Content-Disposition 에 남는다. */
class CommunityFileUploadTest {

    BoardDao dao;
    S3Uploader s3Uploader;
    BoardService service;
    List<Map<String, Object>> savedRows = new ArrayList<>();
    List<String> dispositions = new ArrayList<>();
    List<String> thumbTempNames = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        dao = mock(BoardDao.class);
        s3Uploader = mock(S3Uploader.class);
        service = new BoardService(s3Uploader, dao);
        doAnswer(inv -> {
            savedRows.add(new HashMap<>(inv.getArgument(0)));
            return 1;
        }).when(dao).registerCommunityBoardFiles(anyMap());
        when(s3Uploader.upload(any(MultipartFile.class), anyString(), anyString())).thenAnswer(inv -> {
            dispositions.add(inv.getArgument(2));
            return "https://bucket.s3.amazonaws.com/" + inv.getArgument(1);
        });
        when(s3Uploader.upload(any(File.class), anyString())).thenAnswer(inv -> {
            File f = inv.getArgument(0);
            thumbTempNames.add(f.getName());
            f.delete();
            return "https://bucket.s3.amazonaws.com/" + inv.getArgument(1);
        });
    }

    private static byte[] png() throws Exception {
        BufferedImage img = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    @Test
    void 긴_한글_첨부와_썸네일() throws Exception {
        String pdfName = Normalizer.normalize(
                "2026년 12월 셋째 주 우정교회 주일 예배 주보 및 교회 소식 전체 안내문 최종본 확인 완료.pdf",
                Normalizer.Form.NFD);
        String pngName = Normalizer.normalize("성탄 축하 발표회 단체 사진 원본 고해상도 보정 완료본입니다.PNG", Normalizer.Form.NFD);
        MockMultipartFile pdf = new MockMultipartFile("files", pdfName, "application/pdf", new byte[]{1});
        MockMultipartFile image = new MockMultipartFile("files", pngName, "image/png", png());

        Map<String, Object> params = new HashMap<>();
        params.put("board_idx", 7);
        boolean ok = service.registerCommunityBoard(Arrays.asList(pdf, image), params);

        assertThat(ok).isTrue();
        assertThat(savedRows).hasSize(3); // pdf, png, png 썸네일

        Map<String, Object> pdfRow = savedRows.get(0);
        assertThat((String) pdfRow.get("aws_file_name")).matches("images/files/[0-9a-f]{32}\\.pdf");
        assertThat(pdfRow.get("origin_file_name"))
                .isEqualTo(Normalizer.normalize(pdfName, Normalizer.Form.NFC));
        assertThat(pdfRow.get("ord")).isEqualTo(0);
        assertThat(dispositions.get(0)).contains("filename*=UTF-8''").doesNotContain("\u1100");

        Map<String, Object> imageRow = savedRows.get(1);
        assertThat((String) imageRow.get("aws_file_name")).matches("images/files/[0-9a-f]{32}\\.png");
        assertThat(imageRow.get("ord")).isEqualTo(1);

        Map<String, Object> thumbRow = savedRows.get(2);
        String imageId = ((String) imageRow.get("aws_file_name")).substring("images/files/".length());
        assertThat(thumbRow.get("aws_file_name")).isEqualTo("images/thumbs/" + imageId);
        assertThat(thumbRow.get("ord")).isEqualTo(-1);
        assertThat(thumbTempNames).hasSize(1);
        assertThat(thumbTempNames.get(0)).startsWith("wj-thumb-").endsWith(".png");
    }

    @Test
    void 수정할_때도_같은_규칙() throws Exception {
        when(dao.getFileOrd(3)).thenReturn(2);
        MockMultipartFile doc = new MockMultipartFile("files", "안내.hwp", "application/x-hwp", new byte[]{1});
        Map<String, Object> params = new HashMap<>();
        params.put("board_idx", 3);

        assertThat(service.editCommunityBoard(Arrays.asList(doc), params)).isTrue();

        assertThat((String) savedRows.get(0).get("aws_file_name")).matches("images/files/[0-9a-f]{32}\\.hwp");
        assertThat(savedRows.get(0).get("origin_file_name")).isEqualTo("안내.hwp");
        assertThat(savedRows.get(0).get("ord")).isEqualTo(3);
    }

    @Test
    void 업로드가_실패하면_false() throws Exception {
        when(s3Uploader.upload(any(MultipartFile.class), anyString(), anyString()))
                .thenThrow(new java.io.IOException("File name too long"));
        MockMultipartFile doc = new MockMultipartFile("files", "a.pdf", "application/pdf", new byte[]{1});

        assertThat(service.registerCommunityBoard(Arrays.asList(doc), new HashMap<>())).isFalse();
    }
}
