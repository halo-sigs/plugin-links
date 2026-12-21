package run.halo.links.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.openapi4j.core.model.v3.OAI3;
import org.openapi4j.core.model.v3.OAI3Context;
import org.openapi4j.schema.validator.ValidationContext;
import org.openapi4j.schema.validator.ValidationData;
import org.openapi4j.schema.validator.v3.SchemaValidator;
import org.springframework.dao.OptimisticLockingFailureException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import run.halo.app.extension.ListOptions;
import run.halo.app.extension.Metadata;
import run.halo.app.extension.ReactiveExtensionClient;
import run.halo.app.extension.Scheme;
import run.halo.app.extension.Unstructured;
import run.halo.links.extension.Link;
import run.halo.links.extension.LinkGroup;
import run.halo.links.service.LinkGroupService;
import run.halo.links.support.QueryConditionEvaluator;
import run.halo.links.verification.LinkVerificationRequest;
import run.halo.links.verification.LinkVerificationService;
import run.halo.links.verification.LinkVerificationTriggerResult;
import run.halo.mcpserver.api.McpToolInvocation;
import run.halo.mcpserver.api.McpToolResult;

class LinkToolProviderTest {

    private final ReactiveExtensionClient client = mock(ReactiveExtensionClient.class);
    private final LinkGroupService groups = mock(LinkGroupService.class);
    private final LinkVerificationService verification = mock(LinkVerificationService.class);
    private final LinkToolProvider provider = new LinkToolProvider(client, groups, verification);

    @Test
    void rejectsImplicitGlobalChecksAndAmbiguousScopes() {
        for (var args : List.of(Map.<String, Object>of(),
            Map.<String, Object>of("names", List.of()),
            Map.<String, Object>of("all", true, "groupName", "group-a"),
            Map.<String, Object>of("names", List.of(), "all", true))) {
            assertThat(call("check_links", args).error()).isTrue();
        }
        verify(verification, never()).verify(any(LinkVerificationRequest.class));
    }

    @Test
    void acceptsExplicitGlobalCheckWithoutClaimingCompletion() {
        when(verification.verify(any(LinkVerificationRequest.class)))
            .thenReturn(Mono.just(new LinkVerificationTriggerResult()));
        var result = call("check_links", Map.of("all", true));
        assertThat(result.error()).isFalse();
        assertThat(result.structuredContent()).containsEntry("state", "accepted");
    }

    @Test
    void updatePreservesUnspecifiedFieldsAndCanUngroup() {
        var link = link("one", "group-a");
        link.getSpec().setLogo("https://example.com/logo.png");
        when(client.fetch(Link.class, "one")).thenReturn(Mono.just(link));
        when(client.update(any(Link.class)))
            .thenAnswer(invocation -> Mono.just(invocation.getArgument(0)));
        var result = call("update_link", Map.of("name", "one", "description", "", "groupName", ""));
        assertThat(result.error()).isFalse();
        var captor = ArgumentCaptor.forClass(Link.class);
        verify(client).update(captor.capture());
        assertThat(captor.getValue().getSpec().getGroupName()).isNull();
        assertThat(captor.getValue().getSpec().getDescription()).isEmpty();
        assertThat(captor.getValue().getSpec().getLogo()).isEqualTo("https://example.com/logo.png");
        assertThat(captor.getValue().getSpec().getUrl()).isEqualTo("https://example.com/one");
        verify(verification, never()).verify(any(LinkVerificationRequest.class));
    }

    @Test
    void updatingDescriptionDoesNotValidateAnUnchangedMissingGroup() {
        when(client.fetch(Link.class, "one")).thenReturn(Mono.just(link("one", "missing")));
        when(client.update(any(Link.class)))
            .thenAnswer(invocation -> Mono.just(invocation.getArgument(0)));
        assertThat(call("update_link", Map.of("name", "one", "description", "updated"))
            .error()).isFalse();
        verify(client, never()).fetch(eq(LinkGroup.class), any());
    }

    @Test
    void rejectsInvalidUpdateBeforeWriting() {
        when(client.fetch(Link.class, "one")).thenReturn(Mono.just(link("one", null)));
        assertThat(call("update_link", Map.of("name", "one", "rssEnabled", true)).error()).isTrue();
        assertThat(call("update_link", Map.of("name", "one", "url", "file:///tmp/data"))
            .error()).isTrue();
        assertThat(call("update_link", Map.of("name", "one", "priority", 1.5)).error()).isTrue();
        assertThat(call("update_link", Map.of("name", "one", "privateLink", "yes")).error())
            .isTrue();
        verify(client, never()).update(any(Link.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    void clearingBacklinkProducesValidExtension(String value) {
        var link = link("one", null);
        var settings = new Link.VerificationSpec();
        settings.setBacklinkScanUrl("https://example.com/links");
        link.getSpec().setVerification(settings);
        when(client.fetch(Link.class, "one")).thenReturn(Mono.just(link));
        when(client.update(any(Link.class)))
            .thenAnswer(invocation -> Mono.just(validateLink(invocation.getArgument(0))));

        var response = call("update_link", Map.of("name", "one", "backlinkScanUrl", value,
            "description", "updated"));

        assertThat(response.error()).isFalse();
        assertThat(link.getSpec().getVerification()).isNull();
        assertThat(link.getSpec().getDescription()).isEqualTo("updated");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void creatingDisabledRssWithoutFeedsProducesValidExtension(boolean explicitEmpty) {
        when(client.create(any(Link.class))).thenAnswer(invocation -> {
            Link created = invocation.getArgument(0);
            created.getMetadata().setName("one");
            return Mono.just(validateLink(created));
        });
        var args = new HashMap<String, Object>(Map.of("url", "https://example.com",
            "displayName", "One", "priority", 1, "rssEnabled", false));
        if (explicitEmpty) {
            args.put("feedUrls", List.of());
        }

        var response = call("create_link", args);

        assertThat(response.error()).isFalse();
        assertThat(response.structuredContent()).containsEntry("rss", null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"unconfigured", "clear", "preserve"})
    void disablingRssProducesValidExtension(String scenario) {
        var link = link("one", null);
        if (!scenario.equals("unconfigured")) {
            var rss = new Link.RssSpec();
            rss.setEnabled(true);
            rss.setFeedUrls(List.of("https://example.com/feed.xml"));
            link.getSpec().setRss(rss);
        }
        when(client.fetch(Link.class, "one")).thenReturn(Mono.just(link));
        when(client.update(any(Link.class)))
            .thenAnswer(invocation -> Mono.just(validateLink(invocation.getArgument(0))));
        var args = new HashMap<String, Object>(Map.of("name", "one",
            "rssEnabled", false));
        if (scenario.equals("clear")) {
            args.put("feedUrls", List.of());
        }

        assertThat(call("update_link", args).error()).isFalse();
        if (scenario.equals("preserve")) {
            assertThat(link.getSpec().getRss().getEnabled()).isFalse();
            assertThat(link.getSpec().getRss().getFeedUrls())
                .containsExactly("https://example.com/feed.xml");
        } else {
            assertThat(link.getSpec().getRss()).isNull();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"move_links", "sort_links", "sort_link_groups"})
    void batchReportsConflictsAndContinuesWithOtherResources(String toolName) {
        if (toolName.equals("sort_link_groups")) {
            for (String name : List.of("one", "two")) {
                var group = new LinkGroup();
                group.setMetadata(new Metadata());
                group.getMetadata().setName(name);
                group.setSpec(new LinkGroup.LinkGroupSpec());
                when(client.fetch(LinkGroup.class, name)).thenReturn(Mono.just(group));
            }
            when(client.update(any(LinkGroup.class)))
                .thenReturn(Mono.error(new OptimisticLockingFailureException("conflict")))
                .thenAnswer(invocation -> Mono.just(invocation.getArgument(0)));
        } else {
            for (String name : List.of("one", "two")) {
                when(client.fetch(Link.class, name)).thenReturn(Mono.just(link(name, null)));
            }
            when(client.update(any(Link.class)))
                .thenReturn(Mono.error(new OptimisticLockingFailureException("conflict")))
                .thenAnswer(invocation -> Mono.just(invocation.getArgument(0)));
        }
        var args = new HashMap<String, Object>(Map.of("names", List.of("one", "two")));
        if (toolName.equals("move_links")) {
            args.put("groupName", "");
        }

        var response = call(toolName, args);

        assertThat(response.error()).isFalse();
        var items = (List<?>) response.structuredContent().get("items");
        assertThat(((Map<?, ?>) items.getFirst()).get("code")).isEqualTo("CONFLICT");
        assertThat(((Map<?, ?>) items.get(1)).get("success")).isEqualTo(true);
        assertThat(((Number) response.structuredContent().get("succeeded")).intValue()).isEqualTo(1);
        assertThat(((Number) response.structuredContent().get("failed")).intValue()).isEqualTo(1);
    }

    @Test
    void missingGroupPreventsCreate() {
        when(client.fetch(LinkGroup.class, "missing")).thenReturn(Mono.empty());
        var result = call("create_link", Map.of("url", "https://example.com", "displayName", "Site",
            "groupName", "missing", "priority", 1));
        assertThat(result.error()).isTrue();
        verify(client, never()).create(any(Link.class));
    }

    @Test
    void ungroupedAndVerificationFiltersApplyBeforePagination() {
        var healthy = link("healthy", null);
        healthy.getStatus().setVerification(new Link.VerificationStatus());
        healthy.getStatus().getVerification().setAccess(new Link.AccessStatus());
        healthy.getStatus().getVerification().getAccess().setState(Link.AccessState.ACCESSIBLE);
        var orphan = link("orphan", "deleted-group");
        var ungrouped = link("ungrouped", null);
        var grouped = link("grouped", "existing");
        var group = new LinkGroup();
        group.setMetadata(new Metadata());
        group.getMetadata().setName("existing");
        when(client.listAll(eq(LinkGroup.class), any(), any())).thenReturn(Flux.just(group));
        when(client.listAll(eq(Link.class), any(), any()))
            .thenReturn(Flux.just(healthy, orphan, ungrouped, grouped));
        var result = call("list_links", Map.of("ungrouped", true, "accessState", "UNKNOWN",
            "page", 2, "size", 1));
        assertThat(result.error()).isFalse();
        assertThat(((Number) result.structuredContent().get("total")).intValue()).isEqualTo(2);
        assertThat(result.structuredContent()).containsEntry("hasNext", false);
        var items = (List<?>) result.structuredContent().get("items");
        assertThat(((Map<?, ?>) items.getFirst()).get("name")).isEqualTo("ungrouped");
    }

    @Test
    void moveReportsPartialFailures() {
        when(client.fetch(Link.class, "one")).thenReturn(Mono.just(link("one", "group-a")));
        when(client.fetch(Link.class, "missing")).thenReturn(Mono.empty());
        when(client.update(any(Link.class)))
            .thenAnswer(invocation -> Mono.just(invocation.getArgument(0)));
        var result = call("move_links",
            Map.of("names", List.of("one", "missing"), "groupName", ""));
        assertThat(result.error()).isFalse();
        assertThat(((Number) result.structuredContent().get("succeeded")).intValue()).isEqualTo(1);
        assertThat(((Number) result.structuredContent().get("failed")).intValue()).isEqualTo(1);
    }

    @Test
    void deletionDefaultsToKeepingMemberLinks() {
        var group = new LinkGroup();
        group.setMetadata(new Metadata());
        group.getMetadata().setName("group-a");
        when(groups.deleteLinkGroup("group-a", false)).thenReturn(Mono.just(group));
        assertThat(call("delete_link_group", Map.of("name", "group-a")).error()).isFalse();
        verify(groups).deleteLinkGroup("group-a", false);
    }

    @Test
    void sortingRejectsDuplicateNames() {
        assertThat(call("sort_links", Map.of("names", List.of("one", "one"))).error()).isTrue();
        verify(client, never()).update(any(Link.class));
    }

    @Test
    void resultContainsJsonValuesAndVerificationTimestamp() {
        var link = link("one", null);
        link.getStatus().setVerification(new Link.VerificationStatus());
        link.getStatus().getVerification().setLastCheckedAt(Instant.parse("2026-10-10T00:00:00Z"));
        when(client.fetch(Link.class, "one")).thenReturn(Mono.just(link));
        var result = call("get_link", Map.of("name", "one"));
        assertThat(result.error()).isFalse();
        assertThat(result.structuredContent().get("verification")).isInstanceOf(Map.class);
    }

    @Test
    void validatesSuccessfulCrudAndSortOutputs() {
        var link = link("one", null);
        var group = new LinkGroup();
        group.setMetadata(new Metadata());
        group.getMetadata().setName("group-a");
        group.setSpec(new LinkGroup.LinkGroupSpec());
        group.getSpec().setDisplayName("Group A");
        when(client.fetch(Link.class, "one")).thenReturn(Mono.just(link));
        when(client.fetch(LinkGroup.class, "group-a")).thenReturn(Mono.just(group));
        when(client.create(any(Link.class))).thenReturn(Mono.just(link));
        when(client.create(any(LinkGroup.class))).thenReturn(Mono.just(group));
        when(client.update(any(Link.class))).thenReturn(Mono.just(link));
        when(client.update(any(LinkGroup.class))).thenReturn(Mono.just(group));
        when(client.delete(any(Link.class))).thenReturn(Mono.just(link));
        when(client.listBy(eq(LinkGroup.class), any(), any()))
            .thenReturn(Mono.just(new run.halo.app.extension.ListResult<>(1, 20, 1,
                List.of(group))));
        when(client.listBy(eq(Link.class), any(), any()))
            .thenReturn(Mono.just(new run.halo.app.extension.ListResult<>(1, 20, 1,
                List.of(link))));

        assertThat(call("create_link", Map.of("url", "https://example.com/one",
            "displayName", "One", "priority", 1)).error()).isFalse();
        assertThat(call("create_link_group", Map.of("displayName", "Group A", "priority", 1))
            .error()).isFalse();
        assertThat(call("update_link_group", Map.of("name", "group-a", "displayName", "Group B"))
            .error()).isFalse();
        assertThat(call("sort_links", Map.of("names", List.of("one"))).error()).isFalse();
        assertThat(call("sort_link_groups", Map.of("names", List.of("group-a"))).error()).isFalse();
        assertThat(call("list_links", Map.of()).error()).isFalse();
        assertThat(call("list_link_groups", Map.of()).error()).isFalse();
        assertThat(call("delete_link", Map.of("name", "one")).error()).isFalse();
    }

    @Test
    void validatesSiteMetadataWithMissingImages() {
        var definition = provider.tools()
            .filter(value -> value.name().equals("fetch_site_metadata")).blockFirst();
        var metadata = new run.halo.links.dto.LinkDetailDTO();
        metadata.setTitle("Example");
        metadata.setDescription("");
        McpSchemaAssertions.assertValid(definition, McpSupport.result(metadata));
    }

    @Test
    void shouldCreateAndUpdatePrivateLinkFlag() {
        when(client.create(any(Link.class))).thenAnswer(invocation -> {
            Link created = invocation.getArgument(0);
            created.getMetadata().setName("one");
            return Mono.just(validateLink(created));
        });

        var created = call("create_link", Map.of("url", "https://example.com/one",
            "displayName", "One", "priority", 1, "privateLink", true));

        assertThat(created.error()).isFalse();
        assertThat(created.structuredContent()).containsEntry("privateLink", true);
        var createdCaptor = ArgumentCaptor.forClass(Link.class);
        verify(client).create(createdCaptor.capture());
        assertThat(createdCaptor.getValue().getSpec().getPrivateLink()).isTrue();

        var existing = link("one", null);
        existing.getSpec().setPrivateLink(true);
        when(client.fetch(Link.class, "one")).thenReturn(Mono.just(existing));
        when(client.update(any(Link.class)))
            .thenAnswer(invocation -> Mono.just(invocation.getArgument(0)));

        var updated = call("update_link", Map.of("name", "one", "privateLink", false));

        assertThat(updated.error()).isFalse();
        assertThat(updated.structuredContent()).containsEntry("privateLink", false);
        assertThat(existing.getSpec().getPrivateLink()).isFalse();
    }

    @Test
    void shouldCreateAndUpdatePrivateGroupFlag() {
        when(client.create(any(LinkGroup.class))).thenAnswer(invocation -> {
            LinkGroup created = invocation.getArgument(0);
            created.getMetadata().setName("group-a");
            return Mono.just(created);
        });

        var created = call("create_link_group", Map.of("displayName", "Group A", "priority", 1,
            "privateGroup", true));

        assertThat(created.error()).isFalse();
        assertThat(created.structuredContent()).containsEntry("privateGroup", true);
        var createdCaptor = ArgumentCaptor.forClass(LinkGroup.class);
        verify(client).create(createdCaptor.capture());
        var group = createdCaptor.getValue();
        assertThat(group.getSpec().getPrivateGroup()).isTrue();

        when(client.fetch(LinkGroup.class, "group-a")).thenReturn(Mono.just(group));
        when(client.update(any(LinkGroup.class)))
            .thenAnswer(invocation -> Mono.just(invocation.getArgument(0)));

        var updated = call("update_link_group", Map.of("name", "group-a", "privateGroup", false));

        assertThat(updated.error()).isFalse();
        assertThat(updated.structuredContent()).containsEntry("privateGroup", false);
        assertThat(group.getSpec().getPrivateGroup()).isFalse();
    }

    @Test
    void shouldFilterLinksByOwnPrivateFlag() {
        var privateLink = link("private", null);
        privateLink.getSpec().setPrivateLink(true);
        var unset = link("unset", null);
        var explicitPublic = link("explicit-public", null);
        explicitPublic.getSpec().setPrivateLink(false);
        var links = List.of(privateLink, unset, explicitPublic);
        when(client.listBy(eq(Link.class), any(ListOptions.class), any()))
            .thenAnswer(invocation -> {
                ListOptions options = invocation.getArgument(1);
                var matched = links.stream()
                    .filter(link -> QueryConditionEvaluator.matches(options, link))
                    .toList();
                return Mono.just(new run.halo.app.extension.ListResult<>(1, 20,
                    matched.size(), matched));
            });

        var privateResult = call("list_links", Map.of("privateLink", true));
        assertThat(privateResult.error()).isFalse();
        assertThat(resultNames(privateResult)).containsExactly("private");

        var publicResult = call("list_links", Map.of("privateLink", false));
        assertThat(publicResult.error()).isFalse();
        assertThat(resultNames(publicResult)).containsExactlyInAnyOrder("unset", "explicit-public");
    }

    @Test
    void shouldFilterGroupsByOwnPrivateFlag() {
        var privateGroup = group("private-group", true);
        var publicGroup = group("public-group", false);
        var unsetGroup = group("unset-group", null);
        var groups = List.of(privateGroup, publicGroup, unsetGroup);
        when(client.listBy(eq(LinkGroup.class), any(ListOptions.class), any()))
            .thenAnswer(invocation -> {
                ListOptions options = invocation.getArgument(1);
                var matched = groups.stream()
                    .filter(group -> QueryConditionEvaluator.matches(options, group))
                    .toList();
                return Mono.just(new run.halo.app.extension.ListResult<>(1, 20,
                    matched.size(), matched));
            });

        var privateResult = call("list_link_groups", Map.of("privateGroup", true));
        assertThat(privateResult.error()).isFalse();
        assertThat(resultNames(privateResult)).containsExactly("private-group");

        var publicResult = call("list_link_groups", Map.of("privateGroup", false));
        assertThat(publicResult.error()).isFalse();
        assertThat(resultNames(publicResult))
            .containsExactlyInAnyOrder("public-group", "unset-group");
    }

    private static List<String> resultNames(McpToolResult result) {
        var items = (List<?>) result.structuredContent().get("items");
        return items.stream()
            .map(item -> (String) ((Map<?, ?>) item).get("name"))
            .toList();
    }

    private McpToolResult call(String name, Map<String, Object> args) {
        var tool = provider.tools().filter(value -> value.name().equals(name)).blockFirst();
        return McpSchemaAssertions.assertOutput(tool,
            tool.handler().execute(new McpToolInvocation(name, args)).block());
    }

    private static Link validateLink(Link link) throws Exception {
        var scheme = Scheme.buildFromType(Link.class);
        var context = new ValidationContext<OAI3>(
            new OAI3Context(URI.create("file:/").toURL(), scheme.openApiSchema()));
        var validator = new SchemaValidator(context, null, scheme.openApiSchema());
        var validation = new ValidationData<Link>();
        validator.validate(Unstructured.OBJECT_MAPPER.valueToTree(link), validation);
        assertThat(validation.isValid()).as("Link schema: %s", validation.results()).isTrue();
        return link;
    }

    private static Link link(String name, String group) {
        var link = new Link();
        link.setMetadata(new Metadata());
        link.getMetadata().setName(name);
        link.setSpec(new Link.LinkSpec());
        link.getSpec().setDisplayName(name);
        link.getSpec().setUrl("https://example.com/" + name);
        link.getSpec().setGroupName(group);
        return link;
    }

    private static LinkGroup group(String name, Boolean privateGroup) {
        var group = new LinkGroup();
        group.setMetadata(new Metadata());
        group.getMetadata().setName(name);
        group.setSpec(new LinkGroup.LinkGroupSpec());
        group.getSpec().setDisplayName(name);
        group.getSpec().setPrivateGroup(privateGroup);
        return group;
    }
}
