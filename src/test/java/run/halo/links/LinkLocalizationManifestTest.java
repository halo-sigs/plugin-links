package run.halo.links;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.yaml.snakeyaml.Yaml;

class LinkLocalizationManifestTest {

    private final Yaml yaml = new Yaml();

    @Test
    @SuppressWarnings("unchecked")
    void declaresValidLinkAndLinkGroupLocalizationManifests() throws IOException {
        var resource = new ClassPathResource("extensions/localization-manifest.yaml");
        assertThat(resource.exists()).isTrue();

        Map<String, Object> configMap;
        try (var stream = resource.getInputStream()) {
            configMap = yaml.load(stream);
        }

        assertThat(configMap.get("apiVersion")).isEqualTo("v1alpha1");
        assertThat(configMap.get("kind")).isEqualTo("ConfigMap");

        var metadata = (Map<String, Object>) configMap.get("metadata");
        assertThat(metadata.get("name")).isEqualTo("plugin-links-localization-manifest");
        var labels = (Map<String, Object>) metadata.get("labels");
        assertThat(labels)
            .containsEntry("multilingual.halo.run/resource-manifest", "true")
            .containsEntry("plugin.halo.run/plugin-name", "PluginLinks");

        var data = (Map<String, Object>) configMap.get("data");
        assertThat(data).containsKeys("link.yaml", "link-group.yaml");

        Map<String, Object> linkManifest = yaml.load(data.get("link.yaml").toString());
        assertThat(linkManifest.get("apiVersion")).isEqualTo("core.halo.run/v1alpha1");
        assertThat(linkManifest.get("kind")).isEqualTo("Link");
        assertThat(linkManifest.get("displayName")).isEqualTo("链接");
        assertThat(linkManifest.get("category")).isEqualTo("PLUGIN");
        assertThat(linkManifest.get("order")).isEqualTo(100);
        assertThat(linkManifest.get("titleField")).isEqualTo("displayName");
        assertThat(linkManifest.get("summaryField")).isEqualTo("description");
        assertThat(linkManifest).doesNotContainKeys("permalinkPointer", "visibility");

        var linkFields = (List<Map<String, Object>>) linkManifest.get("fields");
        assertThat(linkFields)
            .extracting(field -> field.get("key"))
            .containsExactly("displayName", "description", "logo", "url");
        assertThat(linkFields.get(0))
            .containsEntry("pointer", "/spec/displayName")
            .containsEntry("type", "TEXT")
            .containsEntry("required", true);
        assertThat(linkFields.get(1))
            .containsEntry("pointer", "/spec/description")
            .containsEntry("type", "TEXT")
            .containsEntry("multiline", true);
        assertThat(linkFields.get(2))
            .containsEntry("pointer", "/spec/logo")
            .containsEntry("type", "IMAGE");
        assertThat(linkFields.get(3))
            .containsEntry("pointer", "/spec/url")
            .containsEntry("type", "LINK");

        Map<String, Object> groupManifest = yaml.load(data.get("link-group.yaml").toString());
        assertThat(groupManifest.get("apiVersion")).isEqualTo("core.halo.run/v1alpha1");
        assertThat(groupManifest.get("kind")).isEqualTo("LinkGroup");
        assertThat(groupManifest.get("displayName")).isEqualTo("链接分组");
        assertThat(groupManifest.get("category")).isEqualTo("PLUGIN");
        assertThat(groupManifest.get("order")).isEqualTo(110);
        assertThat(groupManifest.get("titleField")).isEqualTo("displayName");
        assertThat(groupManifest).doesNotContainKeys("permalinkPointer", "visibility");

        var groupFields = (List<Map<String, Object>>) groupManifest.get("fields");
        assertThat(groupFields)
            .extracting(field -> field.get("key"))
            .containsExactly("displayName");
        assertThat(groupFields.get(0))
            .containsEntry("pointer", "/spec/displayName")
            .containsEntry("type", "TEXT")
            .containsEntry("required", true);
    }

    @Test
    @SuppressWarnings("unchecked")
    void excludesOperationalSettingGroupsFromMultilingualDiscovery() throws IOException {
        var resource = new ClassPathResource("extensions/settings.yaml");
        assertThat(resource.exists()).isTrue();

        Map<String, Object> setting;
        try (var stream = resource.getInputStream()) {
            setting = yaml.load(stream);
        }

        var metadata = (Map<String, Object>) setting.get("metadata");
        var annotations = (Map<String, Object>) metadata.get("annotations");
        assertThat(annotations)
            .containsEntry("multilingual.halo.run/excluded-groups",
                "verification,rss,application,ai");
    }
}
