package run.halo.links.service;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import run.halo.app.core.user.service.RoleService;

@ExtendWith(MockitoExtension.class)
class LinkPrivateAccessCheckerTest {

    @Mock
    RoleService roleService;

    @Test
    void shouldDenyAnonymousUser() {
        var checker = new LinkPrivateAccessChecker(roleService);
        var authentication = new AnonymousAuthenticationToken("key", "anonymousUser",
            List.of(new SimpleGrantedAuthority("ROLE_anonymous")));

        StepVerifier.create(checker.canViewPrivateLinks()
                .contextWrite(ReactiveSecurityContextHolder.withAuthentication(authentication)))
            .expectNext(false)
            .verifyComplete();

        verifyNoInteractions(roleService);
    }

    @Test
    void shouldDenyWhenNoSecurityContext() {
        var checker = new LinkPrivateAccessChecker(roleService);

        StepVerifier.create(checker.canViewPrivateLinks())
            .expectNext(false)
            .verifyComplete();

        verifyNoInteractions(roleService);
    }

    @Test
    void shouldDenyAuthenticatedUserWithoutAuthorities() {
        var checker = new LinkPrivateAccessChecker(roleService);
        var authentication = new UsernamePasswordAuthenticationToken("user", "password", List.of());

        StepVerifier.create(checker.canViewPrivateLinks()
                .contextWrite(ReactiveSecurityContextHolder.withAuthentication(authentication)))
            .expectNext(false)
            .verifyComplete();

        verifyNoInteractions(roleService);
    }

    @Test
    void shouldDelegateRoleResolutionToRoleService() {
        when(roleService.contains(
            Set.of("custom-link-viewer", "role-template-post-view"),
            Set.of(LinkPrivateAccessChecker.LINK_VIEW_ROLE_NAME)))
            .thenReturn(Mono.just(true));
        var checker = new LinkPrivateAccessChecker(roleService);
        var authentication = new UsernamePasswordAuthenticationToken("viewer", "password",
            List.of(
                new SimpleGrantedAuthority("ROLE_custom-link-viewer"),
                new SimpleGrantedAuthority("ROLE_role-template-post-view")
            ));

        StepVerifier.create(checker.canViewPrivateLinks()
                .contextWrite(ReactiveSecurityContextHolder.withAuthentication(authentication)))
            .expectNext(true)
            .verifyComplete();

        verify(roleService).contains(
            Set.of("custom-link-viewer", "role-template-post-view"),
            Set.of(LinkPrivateAccessChecker.LINK_VIEW_ROLE_NAME)
        );
    }

    @Test
    void shouldReturnFalseWhenRoleServiceDoesNotResolveViewRole() {
        when(roleService.contains(
            Set.of("role-template-post-view"),
            Set.of(LinkPrivateAccessChecker.LINK_VIEW_ROLE_NAME)))
            .thenReturn(Mono.just(false));
        var checker = new LinkPrivateAccessChecker(roleService);
        var authentication = new UsernamePasswordAuthenticationToken("user", "password",
            List.of(new SimpleGrantedAuthority("ROLE_role-template-post-view")));

        StepVerifier.create(checker.canViewPrivateLinks()
                .contextWrite(ReactiveSecurityContextHolder.withAuthentication(authentication)))
            .expectNext(false)
            .verifyComplete();
    }

    @Test
    void shouldDenyWhenRoleServiceReturnsEmpty() {
        when(roleService.contains(
            Set.of("role-template-post-view"),
            Set.of(LinkPrivateAccessChecker.LINK_VIEW_ROLE_NAME)))
            .thenReturn(Mono.empty());
        var checker = new LinkPrivateAccessChecker(roleService);
        var authentication = new UsernamePasswordAuthenticationToken("user", "password",
            List.of(new SimpleGrantedAuthority("ROLE_role-template-post-view")));

        StepVerifier.create(checker.canViewPrivateLinks()
                .contextWrite(ReactiveSecurityContextHolder.withAuthentication(authentication)))
            .expectNext(false)
            .verifyComplete();
    }
}
