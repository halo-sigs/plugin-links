<script lang="ts" setup>
import { linksCoreApiClient } from "@/api";
import type { JsonPatchInner, Link, LinkGroupVo } from "@/api/generated";
import {
  accessVerificationStatusMeta,
  backlinkVerificationStatusMeta,
  type LinkVerificationTone,
} from "@/composables/link-verification-status";
import { QK_LINK_GROUPS } from "@/composables/use-group-fetch";
import { invalidateLinkFeedItemSummary } from "@/composables/use-link-feed-item-summary";
import { QK_GROUPS_WITH_LINKS, QK_RSS_GROUPS_WITH_LINKS } from "@/composables/use-link-fetch";
import { Dialog, IconExternalLinkLine, Toast, VTag } from "@halo-dev/components";
import { utils } from "@halo-dev/ui-shared";
import ContextMenu, { type MenuItem } from "@imengyu/vue3-context-menu";
import { useQueryClient } from "@tanstack/vue-query";
import { computed, h } from "vue";
import Delete2LineIcon from "~icons/mingcute/delete-2-line";
import MingcuteEdit4Line from "~icons/mingcute/edit-4-line";
import MingcuteMoveLine from "~icons/mingcute/move-line";
import Rss2FillIcon from "~icons/mingcute/rss-2-fill";
import RiLinkM from "~icons/ri/link-m";
import RiPulseLine from "~icons/ri/pulse-line";

const props = defineProps<{
  selectMode?: boolean;
  sortMode?: boolean;
  link: Link;
  groupName?: string;
  groups?: LinkGroupVo[];
}>();

interface LinkBadgeStatusItem {
  key: "access" | "backlink" | "rss";
  label: string;
  tone: LinkVerificationTone;
  tooltip: string;
}

const emit = defineEmits<{
  (event: "open-edit"): void;
}>();

const queryClient = useQueryClient();

let contextMenuHost: HTMLElement | null = null;

function getContextMenuHost() {
  if (!contextMenuHost || !contextMenuHost.isConnected) {
    contextMenuHost = document.createElement("div");
    contextMenuHost.className = "plugin-links-context-menu-host";
    document.body.appendChild(contextMenuHost);
  }
  return contextMenuHost;
}

function handleClick() {
  if (!props.selectMode && !props.sortMode) {
    emit("open-edit");
  }
}

function handleContextMenu(event: MouseEvent) {
  if (!props.selectMode && !props.sortMode) {
    const moveItems: MenuItem[] = moveTargetGroups.value.map((group) => ({
      label: group.spec?.displayName || group.metadata?.name || "",
      onClick: () => handleMove(group),
    }));

    if (props.groupName) {
      moveItems.push({
        label: "未分组",
        divided: moveItems.length ? "up" : false,
        onClick: () => handleMove(),
      });
    }

    ContextMenu.showContextMenu({
      x: event.x,
      y: event.y,
      theme: "plugin-links-context-menu",
      getContainer: getContextMenuHost,
      zIndex: 999,
      items: [
        {
          label: "编辑链接",
          onClick: () => emit("open-edit"),
          icon: h(MingcuteEdit4Line),
        },
        {
          label: "移动到",
          disabled: !moveItems.length,
          children: moveItems,
          icon: h(MingcuteMoveLine),
        },
        {
          label: "删除链接",
          divided: "up",
          icon: h(Delete2LineIcon),
          customClass: ":uno: !text-danger-strong",
          onClick: handleDelete,
        },
      ],
    });
  }
}

const displayName = computed(() => props.link.spec?.displayName || props.link.metadata.name);
const linkUrl = computed(() => props.link.spec?.url || "");
const moveTargetGroups = computed(
  () => props.groups?.filter((group) => group.metadata?.name && group.metadata.name !== props.groupName) || [],
);

const rssStatusTone = computed<LinkVerificationTone>(() => {
  if (hasPartialRssFailure(props.link)) {
    return "warning";
  }
  if (hasRssFailure(props.link)) {
    return "danger";
  }
  if (props.link.status?.rss?.lastSuccessAt) {
    return "success";
  }
  return "warning";
});

const rssTooltip = computed(() => {
  const rss = props.link.status?.rss;
  const feedCount = rssFeedUrls(props.link).length;
  const feedCountText = feedCount > 1 ? `${feedCount} 个订阅源，` : "";
  if (hasPartialRssFailure(props.link)) {
    return `RSS 部分订阅源获取失败，${feedCountText}缓存 ${rss?.itemCount || 0} 篇`;
  }
  if (hasRssFailure(props.link) && rss?.lastError) {
    return `RSS 获取失败：${rss.lastError}`;
  }
  if (rss?.lastSuccessAt) {
    return `RSS 已启用，${feedCountText}缓存 ${rss.itemCount || 0} 篇`;
  }
  return "RSS 已启用，等待获取";
});

const accessStatusMeta = computed(() => accessVerificationStatusMeta(props.link));
const backlinkStatusMeta = computed(() => backlinkVerificationStatusMeta(props.link));

const accessStatusLabel = computed(() => {
  switch (props.link.status?.verification?.access?.state) {
    case "CHECKING":
      return "检测中";
    case "ACCESSIBLE":
      return "正常";
    case "INACCESSIBLE":
      return "异常";
    default:
      return "待检";
  }
});

const accessTooltip = computed(() => {
  return verificationTooltip(accessStatusMeta.value, props.link.status?.verification?.access?.checkedAt);
});

const backlinkTooltip = computed(() => {
  return verificationTooltip(backlinkStatusMeta.value, props.link.status?.verification?.backlink?.checkedAt);
});

const statusItems = computed<LinkBadgeStatusItem[]>(() => {
  const items: LinkBadgeStatusItem[] = [];

  items.push({
    key: "access",
    label: accessStatusLabel.value,
    tone: accessStatusMeta.value.tone,
    tooltip: accessTooltip.value,
  });

  if (props.link.spec.verification?.backlinkScanUrl) {
    items.push({
      key: "backlink",
      label: "反链",
      tone: backlinkStatusMeta.value.tone,
      tooltip: backlinkTooltip.value,
    });
  }

  if (props.link.spec?.rss?.enabled) {
    items.push({
      key: "rss",
      label: "RSS",
      tone: rssStatusTone.value,
      tooltip: rssTooltip.value,
    });
  }

  return items;
});

const isPrivate = computed(() => Boolean(props.link.spec?.privateLink));
const showStatusDock = computed(
  () => !props.selectMode && !props.sortMode && (statusItems.value.length > 0 || isPrivate.value),
);
const showExternalLink = computed(() => !props.selectMode && !props.sortMode && !!linkUrl.value);

function rssFeedUrls(link: Link) {
  return link.spec?.rss?.feedUrls?.filter((feedUrl) => !!feedUrl?.trim()) || [];
}

function hasPartialRssFailure(link: Link) {
  const feeds = link.status?.rss?.feeds || [];
  return feeds.some((feed) => !!feed.lastError) && feeds.some((feed) => !feed.lastError && feed.lastSuccessAt);
}

function hasRssFailure(link: Link) {
  const feeds = link.status?.rss?.feeds || [];
  if (feeds.length) {
    return feeds.every((feed) => !!feed.lastError);
  }
  return !!link.status?.rss?.lastError;
}

function statusToneColor(tone: LinkVerificationTone): "success" | "warning" | "danger" | "neutral" {
  if (tone === "success" || tone === "warning" || tone === "danger") {
    return tone;
  }
  return "neutral";
}

function verificationTooltip(meta: ReturnType<typeof accessVerificationStatusMeta>, checkedAt?: string) {
  if (!checkedAt) {
    return `${meta.label}：${meta.description}`;
  }
  return `${meta.label}：${meta.description}，${utils.date.format(checkedAt)}`;
}

function handleMove(group?: LinkGroupVo) {
  const targetName = group?.spec?.displayName || "未分组";

  Dialog.warning({
    title: "移动链接",
    description: `确认将 ${displayName.value} 移动到${targetName}吗？`,
    confirmType: "danger",
    onConfirm: () => moveLink(group?.metadata?.name),
  });
}

async function moveLink(groupName?: string) {
  const jsonPatchInner: JsonPatchInner[] = groupName
    ? [{ op: "add", path: "/spec/groupName", value: groupName }]
    : [{ op: "remove", path: "/spec/groupName" }];

  await linksCoreApiClient.link.patchLink({
    name: props.link.metadata.name,
    jsonPatchInner,
  });

  Toast.success("移动成功");
  invalidateLinkQueries();
}

function handleDelete() {
  Dialog.warning({
    title: "是否确认删除当前的链接？",
    description: "删除之后将无法恢复。",
    confirmType: "danger",
    onConfirm: async () => {
      await linksCoreApiClient.link.deleteLink({
        name: props.link.metadata.name,
      });

      Toast.success("删除成功");
      invalidateLinkQueries();
      await invalidateLinkFeedItemSummary(queryClient);
    },
  });
}

function invalidateLinkQueries() {
  queryClient.invalidateQueries({ queryKey: [QK_LINK_GROUPS] });
  queryClient.invalidateQueries({ queryKey: [QK_GROUPS_WITH_LINKS] });
  queryClient.invalidateQueries({ queryKey: [QK_RSS_GROUPS_WITH_LINKS] });
}
</script>
<template>
  <label
    class=":uno: link-badge min-w-0 w-full cursor-pointer"
    :class="{
      ':uno: animate-PluginLinks-flash opacity-50': link.metadata.deletionTimestamp,
      ':uno: cursor-move': sortMode,
      ':uno: link-badge--plain': !showStatusDock,
    }"
    @click="handleClick"
    @contextmenu.prevent="handleContextMenu"
  >
    <div class=":uno: link-badge__main">
      <span v-if="selectMode" class=":uno: link-badge__media">
        <slot name="checkbox"></slot>
      </span>
      <img v-else :src="link.spec?.logo" class=":uno: link-badge__logo" />

      <div class=":uno: link-badge__content">
        <span
          class=":uno: link-badge__title"
          :class="{
            ':uno: line-through': link.metadata.deletionTimestamp,
          }"
          v-tooltip="{
            content: displayName,
            disabled: selectMode || sortMode,
          }"
        >
          {{ displayName }}
        </span>
        <span
          class=":uno: link-badge__url"
          v-tooltip="{
            content: linkUrl,
            disabled: selectMode || sortMode,
          }"
        >
          {{ linkUrl }}
        </span>
      </div>
    </div>

    <div v-if="showStatusDock" class=":uno: link-badge__status-dock" aria-label="链接状态">
      <VTag
        v-if="isPrivate"
        color="neutral"
        variant="soft"
        size="xs"
        title="此链接为私有，仅具有链接查看权限的用户可见"
        aria-label="此链接为私有"
      >
        私有
      </VTag>
      <VTag
        v-for="item in statusItems"
        :key="item.key"
        :color="statusToneColor(item.tone)"
        variant="soft"
        size="xs"
        :title="item.tooltip"
        :aria-label="item.tooltip"
        role="img"
      >
        <template #leftIcon>
          <Rss2FillIcon v-if="item.key === 'rss'" />
          <RiPulseLine v-else-if="item.key === 'access'" />
          <RiLinkM v-else />
        </template>
        {{ item.label }}
      </VTag>
      <a
        v-if="showExternalLink"
        :href="linkUrl"
        target="_blank"
        rel="noreferrer"
        class=":uno: link-badge__external-link"
        :aria-label="`打开 ${displayName}`"
        @click.stop
      >
        <IconExternalLinkLine class=":uno: link-badge__external-icon" />
        <span class=":uno: link-badge__status-label">访问</span>
      </a>
    </div>
  </label>
</template>

<style>
@layer halo-plugins.PluginLinks {
  .plugin-links-context-menu-host {
    position: fixed;
    inset: 0;
    z-index: 999;
    overflow: hidden;
    pointer-events: none;
  }

  .mx-context-menu.plugin-links-context-menu {
    --mx-menu-backgroud: var(--ui-color-surface-elevated);
    --mx-menu-hover-backgroud: var(--ui-color-surface-hover);
    --mx-menu-active-backgroud: var(--ui-color-surface-pressed);
    --mx-menu-open-backgroud: var(--ui-color-surface-selected);
    --mx-menu-open-hover-backgroud: var(--ui-color-surface-selected);
    --mx-menu-divider: var(--ui-color-border);
    --mx-menu-text: var(--ui-color-foreground);
    --mx-menu-hover-text: var(--ui-color-foreground);
    --mx-menu-active-text: var(--ui-color-foreground);
    --mx-menu-open-text: var(--ui-color-foreground);
    --mx-menu-open-hover-text: var(--ui-color-foreground);
    --mx-menu-disabled-text: var(--ui-color-foreground-subtle);
    --mx-menu-shadow-color: transparent;
    --mx-menu-shortcut-text: var(--ui-color-foreground-muted);
    --mx-menu-border-color: var(--ui-color-border);

    position: absolute;
    display: inline-block;
    overflow: visible;
    border-radius: var(--ui-radius-lg);
    background-color: var(--mx-menu-backgroud);
    box-shadow:
      inset 0 0 0 1px var(--mx-menu-border-color),
      var(--ui-shadow-lg);
    color: var(--mx-menu-text);
    pointer-events: all;
    transition: opacity 0.2s ease-in-out;
  }

  .mx-context-menu.plugin-links-context-menu .mx-context-menu-scroll {
    overscroll-behavior: contain;
  }

  .mx-context-menu.plugin-links-context-menu .vue-scroll-rect {
    position: relative;
    width: 100%;
    height: 100%;
    margin: 0;
    overflow: hidden;
  }

  .mx-context-menu.plugin-links-context-menu .vue-scroll-rect > .scroll-content {
    position: relative;
    max-width: 100%;
    max-height: 100%;
    scrollbar-width: none;
  }

  .mx-context-menu.plugin-links-context-menu .vue-scroll-rect > .scroll-content.vertical {
    overflow-y: auto;
  }

  .mx-context-menu.plugin-links-context-menu .vue-scroll-rect > .scrollbar {
    display: none;
  }

  .mx-context-menu.plugin-links-context-menu .mx-context-menu-items {
    position: relative;
    overflow: visible;
    padding: 4px;
  }

  .mx-context-menu.plugin-links-context-menu .mx-context-menu-item-wrapper {
    position: relative;
  }

  .mx-context-menu.plugin-links-context-menu .mx-context-menu-item {
    position: relative;
    display: flex;
    align-items: center;
    justify-content: space-between;
    overflow: visible;
    padding: 5px 8px;
    border-radius: var(--ui-radius-md);
    color: var(--mx-menu-text);
    text-overflow: ellipsis;
    white-space: nowrap;
    cursor: pointer;
    user-select: none;
  }

  .mx-context-menu.plugin-links-context-menu .mx-context-menu-item:hover {
    background-color: var(--mx-menu-hover-backgroud);
    color: var(--mx-menu-hover-text);
  }

  .mx-context-menu.plugin-links-context-menu .mx-context-menu-item:active,
  .mx-context-menu.plugin-links-context-menu .mx-context-menu-item.keyboard-focus {
    background-color: var(--mx-menu-active-backgroud);
    color: var(--mx-menu-active-text);
  }

  .mx-context-menu.plugin-links-context-menu .mx-context-menu-item.open {
    background-color: var(--mx-menu-open-backgroud);
    color: var(--mx-menu-open-text);
  }

  .mx-context-menu.plugin-links-context-menu .mx-context-menu-item.open:hover {
    background-color: var(--mx-menu-open-hover-backgroud);
    color: var(--mx-menu-open-hover-text);
  }

  .mx-context-menu.plugin-links-context-menu .mx-context-menu-item.disabled {
    color: var(--mx-menu-disabled-text);
    cursor: not-allowed;
  }

  .mx-context-menu.plugin-links-context-menu .mx-context-menu-item.disabled:hover,
  .mx-context-menu.plugin-links-context-menu .mx-context-menu-item.disabled:active {
    background-color: transparent;
  }

  .mx-context-menu.plugin-links-context-menu .mx-context-menu-item .mx-item-row {
    display: flex;
    flex-direction: row;
    align-items: center;
    max-width: 100%;
    gap: 0.375rem;
  }

  .mx-context-menu.plugin-links-context-menu .mx-context-menu-item .mx-icon-placeholder {
    position: relative;
    display: flex;
    flex-direction: row;
    align-items: center;
    height: auto;
    overflow: hidden;
  }

  .mx-context-menu.plugin-links-context-menu .mx-context-menu-item .mx-icon-placeholder > svg {
    width: 1rem;
    height: 1rem;
    flex: none;
  }

  .mx-context-menu.plugin-links-context-menu .mx-context-menu-item .label {
    overflow: hidden;
    padding-inline-end: 1rem;
    font-size: 0.8125rem;
    line-height: 1.125rem;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .mx-context-menu.plugin-links-context-menu .mx-right-arrow,
  .mx-context-menu.plugin-links-context-menu .mx-checked-mark {
    width: 0.875rem;
    height: 0.875rem;
    flex: none;
    fill: currentColor;
  }

  .mx-context-menu.plugin-links-context-menu .mx-context-menu-item-separator,
  .mx-context-menu.plugin-links-context-menu .mx-context-menu-item-sperator {
    display: block;
    padding: 4px 0;
  }

  .mx-context-menu.plugin-links-context-menu .mx-context-menu-item-separator::after,
  .mx-context-menu.plugin-links-context-menu .mx-context-menu-item-sperator::after {
    display: block;
    height: 1px;
    background-color: var(--mx-menu-divider);
    content: "";
  }
}
</style>

<style scoped>
@layer halo-plugins.PluginLinks {
  .link-badge {
    display: flex;
    min-height: 4.625rem;
    flex-direction: column;
    gap: 0.4375rem;
    overflow: hidden;
    border: 1px solid var(--ui-color-border);
    border-radius: var(--ui-radius-md);
    background: var(--ui-color-surface-subtle);
    padding: 0.5625rem;
    transition:
      background-color 0.18s ease,
      border-color 0.18s ease;
  }

  .link-badge:hover,
  .link-badge:focus-within {
    border-color: var(--ui-color-border-strong);
    background: var(--ui-color-surface-muted);
  }

  .link-badge--plain {
    min-height: 3.5rem;
    justify-content: center;
  }

  .link-badge__main {
    display: grid;
    min-width: 0;
    grid-template-columns: 1.875rem minmax(0, 1fr);
    align-items: center;
    gap: 0.625rem;
  }

  .link-badge__media {
    display: inline-flex;
    width: 1.875rem;
    height: 1.875rem;
    align-items: center;
    justify-content: center;
  }

  .link-badge__logo {
    width: 1.875rem;
    height: 1.875rem;
    flex: none;
    border-radius: var(--ui-radius-sm);
    background: var(--ui-color-surface);
    object-fit: cover;
    box-shadow: var(--ui-shadow-xs);
    outline: 1px solid var(--ui-color-border);
  }

  .link-badge__content {
    display: flex;
    min-width: 0;
    flex-direction: column;
    gap: 0.0625rem;
  }

  .link-badge__title,
  .link-badge__url {
    display: block;
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .link-badge__title {
    color: var(--ui-color-foreground);
    font-size: 0.8125rem;
    font-weight: 500;
    line-height: 1.125rem;
  }

  .link-badge__url {
    color: var(--ui-color-foreground-muted);
    font-size: 0.75rem;
    line-height: 1rem;
  }

  .link-badge__external-link {
    display: inline-flex;
    height: 1.125rem;
    flex: none;
    align-items: center;
    justify-content: center;
    gap: 0.1875rem;
    overflow: hidden;
    color: var(--ui-color-foreground-muted);
    font-size: 0.625rem;
    font-weight: 500;
    line-height: 1;
    text-decoration: none;
    white-space: nowrap;
    opacity: 0.82;
    transition:
      color 0.18s ease,
      opacity 0.18s ease;
  }

  .link-badge__external-link:hover,
  .link-badge__external-link:focus-visible {
    color: var(--ui-color-foreground-secondary);
    opacity: 1;
  }

  .link-badge__external-icon {
    width: 0.75rem;
    height: 0.75rem;
    flex: none;
  }

  .link-badge__status-dock {
    display: flex;
    min-width: 0;
    flex-wrap: wrap;
    justify-content: flex-start;
    gap: 0.4375rem;
  }
}
</style>
