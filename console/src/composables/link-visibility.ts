import type { Link } from "@/api/generated";
import type { GroupWithLinks } from "@/composables/use-link-fetch";

export type LinkVisibilityFilter = "all" | "public" | "private";

export function isPrivateLink(link: Link, privateGroupNames: ReadonlySet<string>) {
  if (link.spec?.privateLink) {
    return true;
  }
  const groupName = link.spec?.groupName;
  return Boolean(groupName && privateGroupNames.has(groupName));
}

export function filterGroupsByVisibility(groups: GroupWithLinks[], filter: LinkVisibilityFilter) {
  if (filter === "all") {
    return groups;
  }

  const privateGroupNames = new Set<string>();
  for (const { group } of groups) {
    const name = group?.metadata.name;
    if (name && group?.spec?.privateGroup) {
      privateGroupNames.add(name);
    }
  }

  const wantPrivate = filter === "private";
  const filtered = groups.map((groupWithLinks) => ({
    ...groupWithLinks,
    links: groupWithLinks.links.filter((link) => {
      const linkIsPrivate = isPrivateLink(link, privateGroupNames);
      return wantPrivate ? linkIsPrivate : !linkIsPrivate;
    }),
  }));

  if (wantPrivate) {
    return filtered.filter(
      (groupWithLinks) => Boolean(groupWithLinks.group?.spec?.privateGroup) || groupWithLinks.links.length > 0,
    );
  }
  return filtered.filter((groupWithLinks) => groupWithLinks.links.length > 0);
}
