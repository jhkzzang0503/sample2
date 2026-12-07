package demo.board;

import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class BoardUserDetailsService implements UserDetailsService {

    private final UserRepository users;

    public BoardUserDetailsService(UserRepository users) {
        this.users = users;
    }

    @Override
    public BoardUser loadUserByUsername(String loginId) {
        return users.findByLoginId(loginId)
                .map(BoardUser::new)
                .orElseThrow(() -> new UsernameNotFoundException("unknown user"));
    }
}
