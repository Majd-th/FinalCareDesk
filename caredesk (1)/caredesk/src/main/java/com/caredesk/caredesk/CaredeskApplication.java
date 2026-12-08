package com.caredesk.caredesk;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class CaredeskApplication {

	public static void main(String[] args) {
		var context = SpringApplication.run(CaredeskApplication.class, args);
        if (context.getEnvironment().matchesProfiles("bootstrap-admin", "reset-password")) {
            context.close();
        }
	}

}

