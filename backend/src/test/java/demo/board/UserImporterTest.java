package demo.board;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;

@SpringBootTest
class UserImporterTest {

    @Autowired
    UserImporter importer;

    @Autowired
    UserRepository users;

    @Autowired
    PasswordEncoder encoder;

    @Autowired
    ObjectMapper json;

    @TempDir
    Path dir;

    private static String id() {
        return "i" + UUID.randomUUID().toString().substring(0, 12);
    }

    private String hash() {
        return encoder.encode(UUID.randomUUID().toString());
    }

    private Map<String, Object> entry(String loginId, String name, Object role) {
        return Map.of("loginId", loginId, "displayName", name, "role", role, "passwordHash", hash());
    }

    private Path file(Object content) throws Exception {
        Path path = dir.resolve(UUID.randomUUID() + ".json");
        Files.write(path, json.writeValueAsBytes(content));
        return path;
    }

    @Test
    void loginId_기준으로_추가하고_갱신하며_빠진_계정은_남긴다() throws Exception {
        String first = id();
        String second = id();
        importer.importFrom(file(List.of(entry(first, "처음", "USER"), entry(second, "둘째", "USER"))));
        Long firstId = users.findByLoginId(first).orElseThrow().getId();

        var changed = entry(first, "바뀐 이름", "ADMIN");
        importer.importFrom(file(List.of(changed)));

        AppUser updated = users.findByLoginId(first).orElseThrow();
        assertThat(updated.getId()).isEqualTo(firstId);
        assertThat(updated.getDisplayName()).isEqualTo("바뀐 이름");
        assertThat(updated.getRole()).isEqualTo(UserRole.ADMIN);
        assertThat(updated.getPasswordHash()).isEqualTo(changed.get("passwordHash"));
        assertThat(users.findByLoginId(second)).isPresent();
    }

    @Test
    void 한_건이라도_잘못되면_아무것도_바꾸지_않고_값을_알리지_않는다() throws Exception {
        String good = id();
        String secretName = "숨길이름" + "가".repeat(30);
        Object[] wrongEntries = {
                Map.of("loginId", id(), "displayName", "이름", "role", "USER", "passwordHash", "not-a-hash"),
                entry(id(), "이름", "ROOT"),
                entry(id(), "이름", 1),
                entry(good, "중복", "USER"),
                entry("abc", "짧은 ID", "USER"),
                entry("UpperCase", "대문자", "USER"),
                entry(id(), "   ", "USER"),
                entry(id(), secretName, "USER")};

        for (Object wrong : wrongEntries) {
            Path path = file(List.of(entry(good, "정상", "USER"), wrong));
            assertThatThrownBy(() -> importer.importFrom(path))
                    .isInstanceOf(IllegalStateException.class)
                    .hasNoCause()
                    .hasMessageNotContaining("숨길이름")
                    .hasMessageNotContaining("$2");
            assertThat(users.findByLoginId(good)).isEmpty();
        }
    }

    @Test
    void 없는_파일과_깨진_파일은_실패한다() throws Exception {
        Path broken = dir.resolve("broken.json");
        Files.writeString(broken, "[{");
        for (Path path : new Path[] {dir.resolve("none.json"), broken, file(Map.of("loginId", id()))}) {
            assertThatThrownBy(() -> importer.importFrom(path))
                    .isInstanceOf(IllegalStateException.class).hasNoCause();
        }
    }
}
