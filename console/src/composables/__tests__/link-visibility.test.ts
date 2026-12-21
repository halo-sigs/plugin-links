import type { Link, LinkGroup } from "@/api/generated";
import type { GroupWithLinks } from "@/composables/use-link-fetch";
import { describe, expect, it } from "vitest";
import { filterGroupsByVisibility, isPrivateLink } from "../link-visibility";

describe("isPrivateLink", () => {
  it("recognizes private links and links in private groups", () => {
    const privateGroupNames = new Set(["private-group"]);

    expect(isPrivateLink(link("flagged", { privateLink: true }), privateGroupNames)).toBe(true);
    expect(isPrivateLink(link("inherited", { groupName: "private-group" }), privateGroupNames)).toBe(true);
    expect(isPrivateLink(link("public", { groupName: "public-group" }), privateGroupNames)).toBe(false);
  });
});

describe("filterGroupsByVisibility", () => {
  const publicGroup = group("public-group");
  const privateGroup = group("private-group", true);
  const publicLink = link("public", { groupName: "public-group" });
  const individuallyPrivateLink = link("private", { groupName: "public-group", privateLink: true });
  const inheritedPrivateLink = link("inherited", { groupName: "private-group" });
  const groups: GroupWithLinks[] = [
    { group: publicGroup, links: [publicLink, individuallyPrivateLink] },
    { group: privateGroup, links: [inheritedPrivateLink] },
    { group: group("empty-public"), links: [] },
    { group: group("empty-private", true), links: [] },
  ];

  it("keeps only public links and non-empty public groups", () => {
    const result = filterGroupsByVisibility(groups, "public");

    expect(result).toHaveLength(1);
    expect(result[0].group?.metadata.name).toBe("public-group");
    expect(result[0].links.map((item) => item.metadata.name)).toEqual(["public"]);
  });

  it("keeps private links, private groups, and groups with private links", () => {
    const result = filterGroupsByVisibility(groups, "private");

    expect(result.map((item) => item.group?.metadata.name)).toEqual(["public-group", "private-group", "empty-private"]);
    expect(result[0].links.map((item) => item.metadata.name)).toEqual(["private"]);
    expect(result[1].links.map((item) => item.metadata.name)).toEqual(["inherited"]);
  });

  it("returns the original data for the all filter", () => {
    expect(filterGroupsByVisibility(groups, "all")).toBe(groups);
  });
});

function link(name: string, options: { groupName?: string; privateLink?: boolean } = {}): Link {
  return {
    metadata: { name },
    spec: {
      displayName: name,
      url: "https://example.com",
      groupName: options.groupName,
      privateLink: options.privateLink,
    },
  } as Link;
}

function group(name: string, privateGroup = false): LinkGroup {
  return {
    metadata: { name },
    spec: {
      displayName: name,
      privateGroup,
      links: [],
    },
  } as LinkGroup;
}
