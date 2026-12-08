
package com.caredesk.caredeskdesktop;

import com.caredesk.caredeskdesktop.api.LoginResponse;

/** Holds the desktop login response for authenticated REST and gRPC calls. */
public class Session {

    private static LoginResponse currentUser;

    /** Installs the identity and JWT returned by either login flow. */
    public static void login(LoginResponse response) {
        currentUser = response;
    }

    /** Returns the current login response, or null after logout. */
    public static LoginResponse getCurrentUser() {
        return currentUser;
    }

    /** Reports whether the desktop holds a token. Token validity is checked by the server. */
    public static boolean isLoggedIn() {
        return currentUser != null
                && currentUser.token() != null
                && !currentUser.token().isBlank();
    }

    /** Clears the local identity and cancels outstanding doctor schedule work. */
    public static void logout() {
        currentUser = null;
        SceneManager.cancelScheduleRequests();
    }

    /** Checks the session role for desktop navigation and visibility decisions. */
    public static boolean isAdmin() {
        return isLoggedIn() && ("ADMIN".equalsIgnoreCase(currentUser.role())
                || "ROLE_ADMIN".equalsIgnoreCase(currentUser.role()));
    }
}
