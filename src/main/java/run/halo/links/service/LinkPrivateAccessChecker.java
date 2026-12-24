package run.halo.links.service;

import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import run.halo.app.core.user.service.RoleService;
import run.halo.app.infra.AnonymousUserConst;

/**
 * Checks whether the current user is allowed to view private links and link groups.
 *
 * @author halo
 */
@Component
@RequiredArgsConstructor
public class LinkPrivateAccessChecker {

    static final String LINK_VIEW_ROLE_NAME = "role-template-link-view";

    private static final String ROLE_PREFIX = "ROLE_";

    private final RoleService roleService;

    /**
     * Whether the current user has permission to view links. Anonymous users and users
     * without the permission resolve to {@code false}.
     */
    public Mono<Boolean> canViewPrivateLinks() {
        return ReactiveSecurityContextHolder.getContext()
            .map(SecurityContext::getAuthentication)
            .filter(Authentication::isAuthenticated)
            .filter(auth -> !AnonymousUserConst.isAnonymousUser(auth.getName()))
            .map(LinkPrivateAccessChecker::roleNames)
            .filter(roleNames -> !roleNames.isEmpty())
            .flatMap(roleNames -> roleService.contains(roleNames, Set.of(LINK_VIEW_ROLE_NAME)))
            .defaultIfEmpty(false);
    }

    private static Set<String> roleNames(Authentication authentication) {
        return authentication.getAuthorities().stream()
            .map(GrantedAuthority::getAuthority)
            .map(LinkPrivateAccessChecker::toRoleName)
            .collect(Collectors.toSet());
    }

    private static String toRoleName(String authority) {
        return authority.startsWith(ROLE_PREFIX)
            ? authority.substring(ROLE_PREFIX.length())
            : authority;
    }
}
