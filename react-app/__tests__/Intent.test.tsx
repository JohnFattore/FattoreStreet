// @vitest-environment jsdom
import { screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import userEvent from "@testing-library/user-event";
import "@testing-library/jest-dom";
import { Intent } from "../src/pages/Intent";
import {
  buildIntentDocs,
  fileToRoute,
  intentDocs,
  resolveIntentFile,
} from "../src/functions/intentDocs";
import { renderWithRoute } from "./testutils";

const fixture = buildIntentDocs({
  "README.md":
    "# Root\n\nRead [principles](principles.md), then [beta](beta/README.md) and [alpha](alpha/README.md).\n\n| A | B |\n|---|---|\n| 1 | 2 |\n",
  "principles.md": "# Principles\n\n### Be good\nBecause.\n",
  "alpha/README.md": "# Alpha\n\n## Why\n\nSee [leaf](leaf.md).\n",
  "alpha/leaf.md":
    "# Leaf\n\n## Why\n\nApplies [principles](../principles.md) and [outside](https://example.com).\n",
  "beta/README.md": "# Beta\n\n## Why\n\nBack to [root](../README.md).\n",
});

function renderIntent(path: string, docs = fixture) {
  return renderWithRoute(<Intent docs={docs} />, {
    path: "/intent/*",
    initialEntry: path,
  });
}

beforeEach(() => {
  vi.spyOn(window, "scrollTo").mockImplementation(() => {});
});

describe("intentDocs", () => {
  it("maps files to routes", () => {
    expect(fileToRoute("README.md")).toBe("");
    expect(fileToRoute("principles.md")).toBe("principles");
    expect(fileToRoute("alpha/README.md")).toBe("alpha");
    expect(fileToRoute("alpha/leaf.md")).toBe("alpha/leaf");
  });

  it("resolves relative links within the tree only", () => {
    expect(resolveIntentFile("alpha/leaf.md", "../principles.md")).toBe(
      "principles.md",
    );
    expect(resolveIntentFile("alpha/README.md", "leaf.md#why")).toBe(
      "alpha/leaf.md",
    );
    expect(resolveIntentFile("alpha/leaf.md", "../../outside.md")).toBeNull();
    expect(resolveIntentFile("README.md", "https://example.com")).toBeNull();
    expect(resolveIntentFile("README.md", "#anchor")).toBeNull();
  });

  it("orders children by where their parent links to them", () => {
    expect(fixture.get("")?.children).toEqual(["principles", "beta", "alpha"]);
    expect(fixture.get("alpha/leaf")?.parent).toBe("alpha");
    expect(fixture.get("")?.parent).toBeNull();
  });

  it("bundles the real intent tree", () => {
    const root = intentDocs.get("");
    expect(root?.title).toBe("FattoreStreet");
    expect(root?.children).toContain("principles");
    expect(intentDocs.get("portfolio")?.children.length).toBeGreaterThan(0);
  });
});

describe("Intent page", () => {
  it("renders the root node at /intent", () => {
    renderIntent("/intent");
    expect(screen.getByRole("heading", { name: "Root" })).toBeInTheDocument();
    expect(screen.getByRole("table")).toBeInTheDocument();
  });

  it("renders a leaf with its breadcrumb and rewritten links", () => {
    renderIntent("/intent/alpha/leaf");
    expect(screen.getByRole("heading", { name: "Leaf" })).toBeInTheDocument();
    const crumbs = screen.getByRole("navigation", { name: "breadcrumb" });
    expect(crumbs).toHaveTextContent("Root");
    expect(crumbs).toHaveTextContent("Alpha");
    const main = screen.getByRole("heading", { name: "Leaf" }).parentElement!;
    expect(
      Array.from(main.querySelectorAll("a")).find(
        (a) => a.textContent === "principles",
      ),
    ).toHaveAttribute("href", "/intent/principles");
    expect(screen.getByRole("link", { name: "outside" })).toHaveAttribute(
      "target",
      "_blank",
    );
  });

  it("navigates between nodes from the tree", async () => {
    renderIntent("/intent");
    const nav = screen.getByRole("navigation", { name: "Intent tree" });
    await userEvent.click(
      Array.from(nav.querySelectorAll("a")).find(
        (a) => a.textContent === "Beta",
      )!,
    );
    expect(
      await screen.findByRole("heading", { name: "Beta" }),
    ).toBeInTheDocument();
  });

  it("explains an unknown node", () => {
    renderIntent("/intent/nope");
    expect(screen.getByText(/No intent node at/)).toBeInTheDocument();
  });
});
