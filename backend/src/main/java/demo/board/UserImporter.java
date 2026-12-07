package demo.board;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 계정 일괄 등록. 기동할 때 {@code BOARD_USERS_FILE} (레포 밖 UTF-8 JSON 파일)을 읽어 loginId 기준으로 추가 · 갱신한다.
 * 파일에서 빠진 계정은 지우지 않는다. 한 건이라도 잘못되면 아무것도 바꾸지 않고 기동을 멈춘다.
 *
 * <pre>[{"loginId":"…","displayName":"…","role":"USER 또는 ADMIN","passwordHash":"&lt;BCrypt 해시&gt;"}]</pre>
 */
@Component
public class UserImporter implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(UserImporter.class);
    private static final Pattern LOGIN_ID = Pattern.compile("[a-z0-9._-]{4,30}");
    private static final Pattern BCRYPT = Pattern.compile("\\$2[aby]\\$(0[4-9]|[12][0-9]|3[01])\\$[./A-Za-z0-9]{53}");

    record Entry(String loginId, String displayName, UserRole role, String passwordHash) {
    }

    private final UserRepository users;
    private final ObjectMapper json;
    private final String file;

    public UserImporter(UserRepository users, ObjectMapper json, @Value("${BOARD_USERS_FILE:}") String file) {
        this.users = users;
        this.json = json;
        this.file = file;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (file.isBlank()) {
            log.info("BOARD_USERS_FILE 이 없어 계정 일괄 등록을 건너뜁니다");
            return;
        }
        importFrom(Path.of(file));
    }

    @Transactional
    public void importFrom(Path path) {
        List<Entry> entries = read(path);
        validate(entries);
        entries.forEach(this::apply);
        log.info("계정 일괄 등록 완료: {}건", entries.size());
    }

    private List<Entry> read(Path path) {
        try {
            return json.readerFor(new TypeReference<List<Entry>>() { })
                    .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .with(DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
                    .readValue(Files.readAllBytes(path));
        } catch (IOException e) {
            // 원인 메시지에는 파일 내용이 섞일 수 있어 남기지 않는다
            throw new IllegalStateException("계정 일괄 등록 파일을 읽을 수 없습니다 (경로 · JSON 형식 확인)");
        }
    }

    private void validate(List<Entry> entries) {
        if (entries == null) {
            throw new IllegalStateException("계정 일괄 등록 파일이 JSON 배열이 아닙니다");
        }
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < entries.size(); i++) {
            String wrong = wrongField(entries.get(i), seen);
            if (wrong != null) {
                // 값은 남기지 않고 위치와 항목 이름만 알린다
                throw new IllegalStateException("계정 일괄 등록 파일 " + (i + 1) + "번째 항목 오류: " + wrong);
            }
        }
    }

    private static String wrongField(Entry e, Set<String> seen) {
        if (e == null) {
            return "빈 항목";
        }
        if (e.loginId() == null || !LOGIN_ID.matcher(e.loginId()).matches()) {
            return "loginId";
        }
        if (!seen.add(e.loginId())) {
            return "loginId 중복";
        }
        if (e.displayName() == null || e.displayName().isBlank() || e.displayName().strip().length() > 30) {
            return "displayName";
        }
        if (e.role() == null) {
            return "role";
        }
        if (e.passwordHash() == null || !BCRYPT.matcher(e.passwordHash()).matches()) {
            return "passwordHash";
        }
        return null;
    }

    private void apply(Entry e) {
        String displayName = e.displayName().strip();
        users.findByLoginId(e.loginId()).ifPresentOrElse(user -> {
            UserRole before = user.getRole();
            user.update(e.passwordHash(), displayName, e.role());
            if (before != e.role()) {
                logRole(user.getId(), before.name(), e.role());
            }
        }, () -> {
            AppUser user = users.save(new AppUser(e.loginId(), e.passwordHash(), displayName, e.role()));
            if (e.role() == UserRole.ADMIN) {
                logRole(user.getId(), "없음", e.role());
            }
        });
    }

    /** 권한이 바뀌는 처리는 기록한다 (SEC-007). */
    private void logRole(Long userId, String before, UserRole after) {
        log.info("역할 변경: 행위=계정 일괄 등록 userId={} {} -> {}", userId, before, after);
    }
}
