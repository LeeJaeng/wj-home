package org.woojeong.util;

import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 업로드 파일의 S3 키·임시 파일 이름을 원래 이름과 떼어 짧은 ASCII로 만든다.
 *
 * 맥에서 올린 한글 파일 이름(NFD)은 글자마다 자모가 나뉘어 UTF-8로 아주 길어지고,
 * 퍼센트 인코딩하면 세 배가 된다. 그래서 키에는 UUID + 원래 확장자만 쓰고,
 * 원래 이름은 DB 칸(origin_file_name)이나 S3 Content-Disposition으로만 유지한다.
 */
public final class UploadFileNames {

    private static final Pattern SAFE_EXTENSION = Pattern.compile("[a-z0-9]{1,10}");

    private UploadFileNames() {
    }

    /** 원래 이름에서 안전한 확장자(소문자 ASCII 영숫자 1~10자)만 꺼낸다. 없으면 빈 문자열. */
    public static String extension(String originalName) {
        String name = baseName(originalName);
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) {
            return "";
        }
        String ext = name.substring(dot + 1).toLowerCase(Locale.ROOT);
        return SAFE_EXTENSION.matcher(ext).matches() ? ext : "";
    }

    /** dir/UUID(32자)[.ext] 형태의 S3 키. 예: images/staff/3f2a...9c.jpg */
    public static String newKey(String dir, String originalName) {
        String id = UUID.randomUUID().toString().replace("-", "");
        String ext = extension(originalName);
        String prefix = dir.endsWith("/") ? dir : dir + "/";
        return prefix + id + (ext.isEmpty() ? "" : "." + ext);
    }

    /** 키의 마지막 경로 조각(파일 이름 부분). */
    public static String lastSegment(String key) {
        int slash = key.lastIndexOf('/');
        return slash < 0 ? key : key.substring(slash + 1);
    }

    /** 경로를 떼고 NFC로 정규화한 원래 이름. null·빈 값이면 "file". */
    public static String displayName(String originalName) {
        String name = baseName(originalName).trim();
        if (name.isEmpty()) {
            return "file";
        }
        return Normalizer.normalize(name, Normalizer.Form.NFC);
    }

    /**
     * 내려받을 때 원래 이름이 보이도록 하는 Content-Disposition 값 (RFC 6266 / RFC 5987).
     * filename 에는 ASCII 대체 이름을, filename* 에는 UTF-8 원래 이름을 넣는다.
     */
    public static String contentDisposition(String originalName) {
        String name = displayName(originalName);
        return "inline; filename=\"" + asciiFallback(name) + "\"; filename*=UTF-8''" + rfc5987Encode(name);
    }

    /** 로그용: 원래 이름, 이름의 UTF-8 바이트 수, 파일 크기. */
    public static String describe(MultipartFile file) {
        if (file == null) {
            return "(없음)";
        }
        String name = file.getOriginalFilename();
        int nameBytes = name == null ? 0 : name.getBytes(StandardCharsets.UTF_8).length;
        return "\"" + name + "\" (name " + nameBytes + " bytes, size " + file.getSize() + " bytes, " + file.getContentType() + ")";
    }

    static String asciiFallback(String name) {
        StringBuilder sb = new StringBuilder();
        for (char c : name.toCharArray()) {
            if (c >= 0x20 && c < 0x7f && c != '"' && c != '\\') {
                sb.append(c);
            } else {
                sb.append('_');
            }
        }
        return sb.toString();
    }

    static String rfc5987Encode(String value) {
        StringBuilder sb = new StringBuilder();
        for (byte b : value.getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xff;
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || "!#$&+-.^_`|~".indexOf(c) >= 0) {
                sb.append((char) c);
            } else {
                sb.append('%').append(Character.toUpperCase(Character.forDigit(c >> 4, 16)))
                        .append(Character.toUpperCase(Character.forDigit(c & 0xf, 16)));
            }
        }
        return sb.toString();
    }

    private static String baseName(String originalName) {
        if (originalName == null) {
            return "";
        }
        String name = originalName;
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        return slash < 0 ? name : name.substring(slash + 1);
    }
}
