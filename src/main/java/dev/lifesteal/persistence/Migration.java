package dev.lifesteal.persistence;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Collectors;

/** 번호가 붙은 스키마 변경 하나. 배포된 뒤에는 내용을 바꾸지 않는다. */
public record Migration(int version, String name, String sql) {

    /** 배포된 순서대로 나열한다. 새 마이그레이션은 끝에 추가한다. */
    public static final List<Migration> ALL = List.of(fromResource(1, "initial_schema"));

    public static Migration fromResource(int version, String name) {
        String path = "/db/migration/V" + version + "__" + name + ".sql";
        try (InputStream stream = Migration.class.getResourceAsStream(path)) {
            if (stream == null) {
                throw new DatabaseException("마이그레이션 파일이 없습니다: " + path);
            }
            return new Migration(version, name, new String(stream.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException exception) {
            throw new UncheckedIOException("마이그레이션 파일을 읽을 수 없습니다: " + path, exception);
        }
    }

    /** 문장 단위로 나눈다. 세미콜론은 문장 구분에만 쓸 수 있고 트리거 본문은 지원하지 않는다. */
    List<String> statements() {
        String withoutComments = sql.lines()
                .map(line -> line.contains("--") ? line.substring(0, line.indexOf("--")) : line)
                .collect(Collectors.joining("\n"));
        return Arrays.stream(withoutComments.split(";"))
                .map(String::strip)
                .filter(statement -> !statement.isEmpty())
                .toList();
    }

    String checksum() {
        try {
            byte[] normalized = sql.replace("\r\n", "\n").getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(normalized));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("모든 JVM은 SHA-256을 지원해야 합니다.", exception);
        }
    }
}
