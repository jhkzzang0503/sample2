package demo.board;

public record UserResponse(Long id, String loginId, String displayName, UserRole role) {

    public static UserResponse of(BoardUser user) {
        return new UserResponse(user.getId(), user.getUsername(), user.getDisplayName(), user.getRole());
    }
}
