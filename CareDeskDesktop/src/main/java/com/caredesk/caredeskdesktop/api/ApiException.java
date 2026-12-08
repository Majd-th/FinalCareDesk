
package com.caredesk.caredeskdesktop.api;

/** REST failure with a server status, or status zero for a local client failure. */
public class ApiException extends RuntimeException {

    private final int statusCode;

    public ApiException(int statusCode, String message) {
        super(message);
        this.statusCode = statusCode;
    }

    public int getStatusCode() {
        return statusCode;
    }
}
