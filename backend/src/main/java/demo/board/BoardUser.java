package demo.board;

import java.util.Collection;
import java.util.List;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/** 세션에 담기는 로그인 사용자. 비밀번호 해시는 인증 직후 지워진다. */
public class BoardUser implements UserDetails, CredentialsContainer {

    private static final long serialVersionUID = 1L;

    private final Long id;
    private final String loginId;
    private final String displayName;
    private final UserRole role;
    private String passwordHash;

    public BoardUser(AppUser user) {
        this.id = user.getId();
        this.loginId = user.getLoginId();
        this.displayName = user.getDisplayName();
        this.role = user.getRole();
        this.passwordHash = user.getPasswordHash();
    }

    public Long getId() { return id; }
    public String getDisplayName() { return displayName; }
    public UserRole getRole() { return role; }

    @Override
    public String getUsername() { return loginId; }

    @Override
    public String getPassword() { return passwordHash; }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }

    @Override
    public void eraseCredentials() {
        passwordHash = null;
    }
}
