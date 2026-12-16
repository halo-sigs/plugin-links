<script lang="ts" setup>
import type { Link, LinkFeedUnreadSummary, RssFeedStatus } from "@/api/generated";
import {
  aggregateLinkFeedStatusMeta,
  linkFeedStatusMeta,
  linkTitle,
  rssFeedUrls,
  statusSortWeight,
  type LinkFeedStatusTone,
} from "@/composables/link-feed-status";
import { linkFeedUnreadCount } from "@/composables/use-link-feed-unread-summary";
import {
  VAlert,
  VButton,
  VDescription,
  VDescriptionItem,
  VEmpty,
  VModal,
  VSpace,
  VStatusDot,
  VTag,
  type StatusDotState,
} from "@halo-dev/components";
import { utils } from "@halo-dev/ui-shared";
import { computed, useTemplateRef } from "vue";

const props = defineProps<{
  links: Link[];
  selectedLinkName: string;
  unreadSummary?: LinkFeedUnreadSummary;
}>();

const emit = defineEmits<{
  (event: "close"): void;
}>();

interface DetailItem {
  label: string;
  value: string;
}

interface FeedDetail {
  itemCount: number;
  items: DetailItem[];
  label: string;
  status: RssFeedStatus;
  tone: LinkFeedStatusTone;
  url: string;
}

interface AttentionDetail {
  description: string;
  label: string;
  name: string;
  title: string;
  tone: LinkFeedStatusTone;
}

const modal = useTemplateRef<InstanceType<typeof VModal> | null>("modal");

const selectedLink = computed(() => {
  return props.selectedLinkName ? props.links.find((link) => link.metadata.name === props.selectedLinkName) : undefined;
});

const isAggregate = computed(() => !selectedLink.value);
const modalTitle = computed(() => (isAggregate.value ? "全部订阅状态" : `${linkTitle(selectedLink.value!)} 状态`));
const aggregateStatus = computed(() => aggregateLinkFeedStatusMeta(props.links));
const selectedStatus = computed(() =>
  selectedLink.value ? linkFeedStatusMeta(selectedLink.value) : aggregateStatus.value,
);
const totalItemCount = computed(() =>
  props.links.reduce((total, link) => total + (link.status?.rss?.itemCount || 0), 0),
);
const totalUnreadCount = computed(() => props.unreadSummary?.totalUnreadCount || 0);
const selectedUnreadCount = computed(() => linkFeedUnreadCount(props.unreadSummary, selectedLink.value?.metadata.name));

const selectedOverviewDetails = computed<DetailItem[]>(() => {
  const link = selectedLink.value;
  if (!link) {
    return [];
  }
  const rss = link.status?.rss;
  return [
    { label: "订阅源数量", value: `${rssFeedUrls(link).length}` },
    { label: "缓存文章", value: `${rss?.itemCount || 0}` },
    { label: "未读文章", value: `${selectedUnreadCount.value}` },
    { label: "失败次数", value: `${rss?.failureCount || 0}` },
  ];
});

const selectedActivityDetails = computed<DetailItem[]>(() => {
  const link = selectedLink.value;
  if (!link) {
    return [];
  }
  const rss = link.status?.rss;
  return [
    { label: "最近获取", value: formatDate(rss?.lastFetchedAt) },
    { label: "最近成功", value: formatDate(rss?.lastSuccessAt) },
    { label: "最新文章", value: formatDate(rss?.latestPublishedAt) },
    { label: "最后错误", value: rss?.lastError || "无" },
  ];
});

const aggregateDetails = computed<DetailItem[]>(() => [
  { label: "订阅数量", value: `${props.links.length}` },
  { label: "缓存文章", value: `${totalItemCount.value}` },
  { label: "未读文章", value: `${totalUnreadCount.value}` },
  { label: "需关注", value: `${props.links.filter((link) => linkFeedStatusMeta(link).state !== "success").length}` },
]);

const feedDetails = computed<FeedDetail[]>(() => {
  const link = selectedLink.value;
  if (!link) {
    return [];
  }
  const statusByUrl = new Map((link.status?.rss?.feeds || []).map((feed) => [feed.url || "", feed]));
  return rssFeedUrls(link).map((url) => {
    const status = statusByUrl.get(url) || ({ url } as RssFeedStatus);
    return {
      url,
      status,
      itemCount: status.itemCount || 0,
      tone: feedStatusTone(status),
      label: feedStatusLabel(status),
      items: [
        { label: "最近获取", value: formatDate(status.lastFetchedAt) },
        { label: "最近成功", value: formatDate(status.lastSuccessAt) },
        { label: "最新文章", value: formatDate(status.latestPublishedAt) },
        { label: "缓存文章", value: `${status.itemCount || 0}` },
        { label: "失败次数", value: `${status.failureCount || 0}` },
        { label: "最后错误", value: status.lastError || "无" },
      ],
    };
  });
});

const subscriptionsNeedingAttention = computed<AttentionDetail[]>(() => {
  return [...props.links]
    .filter((link) => linkFeedStatusMeta(link).state !== "success")
    .sort((left, right) => statusSortWeight(left) - statusSortWeight(right))
    .map((link) => {
      const meta = linkFeedStatusMeta(link);
      return {
        name: link.metadata.name,
        title: linkTitle(link),
        label: meta.label,
        description: link.status?.rss?.lastError || meta.description,
        tone: meta.tone,
      };
    });
});

function formatDate(value?: string) {
  if (!value) {
    return "无";
  }
  return utils.date.format(value);
}

function feedStatusTone(status: RssFeedStatus): LinkFeedStatusTone {
  if (status.lastError) {
    return "danger";
  }
  if (status.lastSuccessAt) {
    return "success";
  }
  return "muted";
}

function feedStatusLabel(status: RssFeedStatus) {
  if (status.lastError) {
    return "获取失败";
  }
  if (status.lastSuccessAt) {
    return "正常";
  }
  return "等待获取";
}

function toneColor(tone: LinkFeedStatusTone): "success" | "warning" | "danger" | "neutral" {
  if (tone === "success" || tone === "warning" || tone === "danger") {
    return tone;
  }
  return "neutral";
}

function toneState(tone: LinkFeedStatusTone): StatusDotState {
  if (tone === "danger") {
    return "error";
  }
  if (tone === "muted") {
    return "default";
  }
  return tone;
}
</script>

<template>
  <VModal
    ref="modal"
    layer-closable
    :centered="false"
    :title="modalTitle"
    :mount-to-body="true"
    :width="760"
    @close="emit('close')"
  >
    <div class=":uno: feed-status-modal">
      <VAlert
        :color="toneColor(selectedStatus.tone)"
        :title="selectedStatus.label"
        :description="selectedStatus.description"
        :closable="false"
      />

      <section class=":uno: feed-status-modal__section">
        <VDescription :title="isAggregate ? '汇总' : '订阅信息'" :columns="4" size="sm" bordered>
          <VDescriptionItem
            v-for="item in isAggregate ? aggregateDetails : selectedOverviewDetails"
            :key="item.label"
            :label="item.label"
          >
            <span class=":uno: font-semibold tabular-nums">{{ item.value }}</span>
          </VDescriptionItem>
        </VDescription>
      </section>

      <section v-if="selectedLink" class=":uno: feed-status-modal__section">
        <VDescription title="运行状态" :columns="2" size="sm" bordered>
          <VDescriptionItem
            v-for="item in selectedActivityDetails"
            :key="item.label"
            :label="item.label"
            :content="item.value"
          />
        </VDescription>
      </section>

      <section v-if="selectedLink" class=":uno: feed-status-modal__section">
        <div class=":uno: feed-status-modal__section-heading">
          <h3 class=":uno: feed-status-modal__section-title">
            订阅源
            <span class=":uno: feed-status-modal__section-note">{{ feedDetails.length }} 个源</span>
          </h3>
        </div>
        <div class=":uno: feed-status-modal__feeds">
          <article v-for="feed in feedDetails" :key="feed.url" class=":uno: feed-status-modal__feed">
            <div class=":uno: feed-status-modal__feed-header">
              <VStatusDot :state="toneState(feed.tone)" :label="feed.label" />
              <strong class=":uno: feed-status-modal__feed-url">{{ feed.url }}</strong>
              <VTag :color="toneColor(feed.tone)" size="sm" variant="soft">{{ feed.label }}</VTag>
            </div>
            <dl class=":uno: feed-status-modal__feed-grid">
              <div v-for="item in feed.items" :key="item.label">
                <dt>{{ item.label }}</dt>
                <dd>{{ item.value }}</dd>
              </div>
            </dl>
          </article>
        </div>
      </section>

      <section v-else class=":uno: feed-status-modal__section">
        <div class=":uno: feed-status-modal__section-heading">
          <h3 class=":uno: feed-status-modal__section-title">需要关注</h3>
        </div>
        <div v-if="subscriptionsNeedingAttention.length" class=":uno: feed-status-modal__feeds">
          <article
            v-for="link in subscriptionsNeedingAttention"
            :key="link.name"
            class=":uno: feed-status-modal__attention-row"
          >
            <VStatusDot :state="toneState(link.tone)" :label="link.label" />
            <div class=":uno: feed-status-modal__attention-copy">
              <strong class=":uno: feed-status-modal__attention-title">{{ link.title }}</strong>
              <p class=":uno: feed-status-modal__description">{{ link.description }}</p>
            </div>
            <VTag :color="toneColor(link.tone)" size="sm" variant="soft">{{ link.label }}</VTag>
          </article>
        </div>
        <VEmpty v-else size="sm" :show-image="false" title="所有订阅最近均成功获取" />
      </section>
    </div>

    <template #footer>
      <VSpace>
        <VButton @click="modal?.close()">关闭</VButton>
      </VSpace>
    </template>
  </VModal>
</template>

<style scoped>
@layer halo-plugins.PluginLinks {
  .feed-status-modal {
    --feed-status-line: var(--ui-color-border);
    --feed-status-line-soft: var(--ui-color-border);
    --feed-status-muted: var(--ui-color-foreground-muted);
    --feed-status-text: var(--ui-color-foreground);
    --feed-status-surface: var(--ui-color-surface-subtle);

    display: flex;
    flex-direction: column;
    gap: 1.125rem;
    color: var(--feed-status-text);
  }

  .feed-status-modal__description {
    margin: 0;
    color: var(--ui-color-foreground-secondary);
    font-size: 0.8125rem;
    line-height: 1.25rem;
  }

  .feed-status-modal__section {
    min-width: 0;
  }

  .feed-status-modal__section-heading {
    display: flex;
    min-width: 0;
    align-items: center;
    justify-content: space-between;
    gap: 0.75rem;
    margin-bottom: 0.5rem;
  }

  .feed-status-modal__section-title {
    display: flex;
    min-width: 0;
    align-items: baseline;
    gap: 0.375rem;
    margin: 0;
    color: var(--feed-status-text);
    font-size: 0.8125rem;
    font-weight: 650;
    line-height: 1.25rem;
  }

  .feed-status-modal__section-note {
    color: var(--feed-status-muted);
    font-size: 0.75rem;
    font-weight: 500;
    line-height: 1rem;
  }

  .feed-status-modal__feed-grid dt {
    color: var(--feed-status-muted);
    font-size: 0.75rem;
    line-height: 1rem;
  }

  .feed-status-modal__feed-grid dd {
    min-width: 0;
    overflow-wrap: anywhere;
    margin: 0;
    color: var(--feed-status-text);
    font-size: 0.8125rem;
    line-height: 1.25rem;
  }

  .feed-status-modal__feeds {
    overflow: hidden;
    border: 1px solid var(--feed-status-line);
    border-radius: 10px;
    background: var(--ui-color-surface);
  }

  .feed-status-modal__feed {
    min-width: 0;
    border-top: 1px solid var(--feed-status-line-soft);
    padding: 0.875rem;
  }

  .feed-status-modal__feed:first-child,
  .feed-status-modal__attention-row:first-child {
    border-top: 0;
  }

  .feed-status-modal__feed-header {
    display: grid;
    min-width: 0;
    grid-template-columns: auto minmax(0, 1fr) auto;
    align-items: center;
    gap: 0.625rem;
  }

  .feed-status-modal__feed-url,
  .feed-status-modal__attention-title {
    min-width: 0;
    overflow-wrap: anywhere;
    color: var(--feed-status-text);
    font-size: 0.8125rem;
    font-weight: 600;
    line-height: 1.25rem;
  }

  .feed-status-modal__feed-grid {
    display: grid;
    overflow: hidden;
    border: 1px solid var(--feed-status-line-soft);
    border-radius: 8px;
    grid-template-columns: repeat(3, minmax(0, 1fr));
    margin: 0.75rem 0 0;
    background: var(--feed-status-surface);
  }

  .feed-status-modal__feed-grid div {
    min-width: 0;
    border-left: 1px solid var(--feed-status-line-soft);
    border-top: 1px solid var(--feed-status-line-soft);
    padding: 0.5625rem 0.625rem;
  }

  .feed-status-modal__feed-grid div:nth-child(3n + 1) {
    border-left: 0;
  }

  .feed-status-modal__feed-grid div:nth-child(-n + 3) {
    border-top: 0;
  }

  .feed-status-modal__attention-row {
    display: grid;
    min-width: 0;
    grid-template-columns: auto minmax(0, 1fr) auto;
    align-items: center;
    gap: 0.75rem;
    border-top: 1px solid var(--feed-status-line-soft);
    padding: 0.875rem;
  }

  .feed-status-modal__attention-copy {
    min-width: 0;
  }

  @media (max-width: 767px) {
    .feed-status-modal__feed-grid {
      grid-template-columns: minmax(0, 1fr);
    }

    .feed-status-modal__feed-grid div,
    .feed-status-modal__feed-grid div:nth-child(3n + 1),
    .feed-status-modal__feed-grid div:nth-child(-n + 3) {
      border-left: 0;
      border-top: 1px solid var(--feed-status-line-soft);
    }

    .feed-status-modal__feed-grid div:first-child {
      border-top: 0;
    }

    .feed-status-modal__attention-row,
    .feed-status-modal__feed-header {
      grid-template-columns: minmax(0, 1fr);
    }
  }
}
</style>
