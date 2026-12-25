package run.halo.links.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static run.halo.app.extension.index.query.Queries.equal;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import run.halo.app.extension.ListOptions;
import run.halo.app.extension.Metadata;
import run.halo.app.extension.ReactivePresentationExtensionClient;
import run.halo.links.extension.Link;
import run.halo.links.extension.LinkGroup;
import run.halo.links.service.LinkPrivateAccessChecker;
import run.halo.links.support.QueryConditionEvaluator;

class LinkPublicQueryServiceImplTest {

    private static final Instant DELETION_TIME = Instant.parse("2026-05-20T10:00:00Z");

    private static final List<String> VISIBLE_LINK_NAMES = List.of(
        "public-ungrouped",
        "public-explicit",
        "public-in-unset",
        "orphan",
        "deleted-group-link"
    );

    private static final List<String> LIVE_LINK_NAMES = List.of(
        "public-ungrouped",
        "public-explicit",
        "public-in-unset",
        "private-flag",
        "private-group",
        "private-both",
        "private-group-two",
        "orphan",
        "deleted-group-link"
    );

    private static LinkPrivateAccessChecker checker(boolean canViewPrivate) {
        var checker = mock(LinkPrivateAccessChecker.class);
        when(checker.canViewPrivateLinks()).thenReturn(Mono.just(canViewPrivate));
        return checker;
    }

    private static LinkGroup group(String name, Boolean privateGroup, boolean deleted) {
        var group = new LinkGroup();
        var metadata = new Metadata();
        metadata.setName(name);
        if (deleted) {
            metadata.setDeletionTimestamp(DELETION_TIME);
        }
        group.setMetadata(metadata);
        var spec = new LinkGroup.LinkGroupSpec();
        spec.setDisplayName(name);
        spec.setPrivateGroup(privateGroup);
        group.setSpec(spec);
        return group;
    }

    private static Link link(String name, String groupName, Boolean privateLink,
        boolean deleted) {
        var link = new Link();
        var metadata = new Metadata();
        metadata.setName(name);
        if (deleted) {
            metadata.setDeletionTimestamp(DELETION_TIME);
        }
        link.setMetadata(metadata);
        var spec = new Link.LinkSpec();
        spec.setDisplayName(name);
        spec.setUrl("https://example.com");
        spec.setGroupName(groupName);
        spec.setPrivateLink(privateLink);
        link.setSpec(spec);
        return link;
    }

    private static List<LinkGroup> groups() {
        return List.of(
            group("public-unset", null, false),
            group("public-false-group", false, false),
            group("secret", true, false),
            group("secret-two", true, false),
            group("deleted-secret", true, true),
            group("deleted-public", false, true)
        );
    }

    private static List<Link> links() {
        return List.of(
            link("public-ungrouped", null, null, false),
            link("public-explicit", "public-false-group", false, false),
            link("public-in-unset", "public-unset", null, false),
            link("private-flag", "public-false-group", true, false),
            link("private-group", "secret", null, false),
            link("private-both", "secret", true, false),
            link("private-group-two", "secret-two", null, false),
            link("orphan", "missing", null, false),
            link("deleted-group-link", "deleted-secret", null, false),
            link("deleted-public", "public-false-group", false, true)
        );
    }

    private static ReactivePresentationExtensionClient client(List<LinkGroup> groups,
        List<Link> links) {
        var client = mock(ReactivePresentationExtensionClient.class);
        lenient().when(client.listAll(eq(LinkGroup.class), any(ListOptions.class),
                any(Sort.class)))
            .thenAnswer(invocation -> {
                ListOptions options = invocation.getArgument(1);
                return Flux.fromIterable(groups)
                    .filter(group -> QueryConditionEvaluator.matches(options, group));
            });
        lenient().when(client.listAll(eq(Link.class), any(ListOptions.class), any(Sort.class)))
            .thenAnswer(invocation -> {
                ListOptions options = invocation.getArgument(1);
                return Flux.fromIterable(links)
                    .filter(link -> QueryConditionEvaluator.matches(options, link));
            });
        return client;
    }

    @Test
    void shouldExcludePrivateGroupsFromGroupListingForNonViewer() {
        var service = new LinkPublicQueryServiceImpl(client(groups(), links()), checker(false));

        StepVerifier.create(service.listAllGroups(ListOptions.builder().build()))
            .assertNext(groups -> assertThat(groups)
                .extracting(group -> group.getMetadata().getName())
                .containsExactlyInAnyOrder("public-unset", "public-false-group"))
            .verifyComplete();
    }

    @Test
    void shouldKeepGroupListingUnfilteredForViewer() {
        var service = new LinkPublicQueryServiceImpl(client(groups(), links()), checker(true));

        StepVerifier.create(service.listAllGroups(ListOptions.builder().build()))
            .assertNext(groups -> assertThat(groups)
                .extracting(group -> group.getMetadata().getName())
                .containsExactlyInAnyOrder(
                    "public-unset", "public-false-group", "secret", "secret-two"))
            .verifyComplete();
    }

    @Test
    void shouldExcludePrivateAndDeletedLinksForNonViewer() {
        var service = new LinkPublicQueryServiceImpl(client(groups(), links()), checker(false));

        StepVerifier.create(service.listAll(ListOptions.builder().build(), Sort.unsorted()))
            .assertNext(links -> assertThat(links)
                .extracting(link -> link.getMetadata().getName())
                .containsExactlyInAnyOrderElementsOf(VISIBLE_LINK_NAMES))
            .verifyComplete();
    }

    @Test
    void shouldKeepLinkListingUnfilteredForViewerExceptDeleted() {
        var service = new LinkPublicQueryServiceImpl(client(groups(), links()), checker(true));

        StepVerifier.create(service.listAll(ListOptions.builder().build(), Sort.unsorted()))
            .assertNext(links -> assertThat(links)
                .extracting(link -> link.getMetadata().getName())
                .containsExactlyInAnyOrderElementsOf(LIVE_LINK_NAMES))
            .verifyComplete();
    }

    @Test
    void shouldApplySinglePrivateGroupFilter() {
        var groups = List.of(
            group("public-false-group", false, false),
            group("secret", true, false)
        );
        var links = List.of(
            link("public-link", "public-false-group", null, false),
            link("secret-link", "secret", null, false)
        );
        var service = new LinkPublicQueryServiceImpl(client(groups, links), checker(false));

        StepVerifier.create(service.listAll(ListOptions.builder().build(), Sort.unsorted()))
            .assertNext(result -> assertThat(result)
                .extracting(link -> link.getMetadata().getName())
                .containsExactly("public-link"))
            .verifyComplete();
    }

    @Test
    void shouldIgnoreDeletedPrivateGroupWhenFilteringLinks() {
        var links = List.of(link("stale-group-link", "deleted-secret", null, false));
        var service = new LinkPublicQueryServiceImpl(client(groups(), links), checker(false));

        StepVerifier.create(service.listAll(ListOptions.builder().build(), Sort.unsorted()))
            .assertNext(result -> assertThat(result)
                .extracting(link -> link.getMetadata().getName())
                .containsExactly("stale-group-link"))
            .verifyComplete();
    }

    @Test
    void shouldApplyVisibilityRulesToCount() {
        var links = links();
        var client = client(groups(), links);
        when(client.countBy(eq(Link.class), any(ListOptions.class)))
            .thenAnswer(invocation -> {
                ListOptions options = invocation.getArgument(1);
                var count = links.stream()
                    .filter(link -> QueryConditionEvaluator.matches(options, link))
                    .count();
                return Mono.just(count);
            });
        var service = new LinkPublicQueryServiceImpl(client, checker(false));

        StepVerifier.create(service.count())
            .expectNext(VISIBLE_LINK_NAMES.size())
            .verifyComplete();
    }

    @Test
    void shouldDelegatePrivateVisibilityDecision() {
        var service = new LinkPublicQueryServiceImpl(
            mock(ReactivePresentationExtensionClient.class),
            checker(true));

        StepVerifier.create(service.canViewPrivateLinks())
            .expectNext(true)
            .verifyComplete();
    }

    @Test
    void shouldCombineVisibilityRulesWithExistingOptions() {
        var service = new LinkPublicQueryServiceImpl(client(groups(), links()), checker(false));
        var options = ListOptions.builder()
            .andQuery(equal("spec.groupName", "public-false-group"))
            .build();

        StepVerifier.create(service.listAll(options, Sort.unsorted()))
            .assertNext(links -> assertThat(links)
                .extracting(link -> link.getMetadata().getName())
                .containsExactly("public-explicit"))
            .verifyComplete();
    }
}
