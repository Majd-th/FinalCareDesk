package com.caredesk.caredesk.security;

import com.caredesk.caredesk.model.Users;
import com.caredesk.caredesk.repository.UsersRepository;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.userdetails.*;
import org.springframework.stereotype.Service;

import java.util.Locale;

@Service
public class CustomUserDetailsService implements UserDetailsService {

    private final UsersRepository users;

    public CustomUserDetailsService(UsersRepository users) {
        this.users = users;
    }

    @Override
    public UserDetails loadUserByUsername(String email)
            throws UsernameNotFoundException {

        Users user = users.findByEmail(email)
                .orElseThrow(() ->
                        new UsernameNotFoundException("User not found"));

        return toDetails(user);
    }

    public UserDetails loadUserById(Long id) {
        return toDetails(users.findById(id)
                .orElseThrow(() -> new UsernameNotFoundException("User not found")));
    }

    private UserDetails toDetails(Users user) {
        if (!user.isActive()) {
            throw new UsernameNotFoundException("User not found");
        }
        String role = user.getRole()
                .getName()
                .toUpperCase(Locale.ROOT)
                .replaceFirst("^ROLE_", "");

        return new CustomUserDetails(
                user.getId(),
                user.getEmail(),
                user.getPasswordHash(),
                AuthorityUtils.createAuthorityList("ROLE_" + role)
        );
    }
}
