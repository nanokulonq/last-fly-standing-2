package game;

final class AuthFailure extends RuntimeException {
    final int status;
    AuthFailure(int status, String message) { super(message); this.status = status; }
}
