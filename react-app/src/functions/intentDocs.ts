// The intent tree (repo-root intent/) bundled into the web app at build
// time, so the /intent pages always match the tree that was merged.

export interface IntentDoc {
  // Path relative to intent/, e.g. "portfolio/holdings.md"
  file: string;
  // Route under /intent: "" for the root, "portfolio" for a branch README,
  // "portfolio/holdings" for a leaf
  route: string;
  title: string;
  body: string;
  // Route of the parent branch, null for the root
  parent: string | null;
  // Child routes in the order the node itself links to them
  children: string[];
}

const GLOB_PREFIX = "../../../intent/";

const rawFiles = import.meta.glob("../../../intent/**/*.md", {
  query: "?raw",
  import: "default",
  eager: true,
}) as Record<string, string>;

export function fileToRoute(file: string): string {
  const withoutExt = file.replace(/\.md$/, "");
  if (withoutExt === "README") return "";
  return withoutExt.replace(/\/README$/, "");
}

function dirOf(file: string): string {
  const slash = file.lastIndexOf("/");
  return slash === -1 ? "" : file.slice(0, slash);
}

function titleOf(body: string, file: string): string {
  const heading = body.match(/^#\s+(.+)$/m);
  return heading ? heading[1].trim() : file;
}

// Resolves a relative Markdown link from one intent file to the file it
// names, or null when it leaves the tree or isn't a Markdown link.
export function resolveIntentFile(
  fromFile: string,
  href: string,
): string | null {
  if (/^[a-z][a-z0-9+.-]*:/i.test(href) || href.startsWith("/")) return null;
  const [path] = href.split("#");
  if (!path) return null;
  const segments = dirOf(fromFile) ? dirOf(fromFile).split("/") : [];
  for (const part of path.split("/")) {
    if (part === "" || part === ".") continue;
    if (part === "..") {
      if (segments.length === 0) return null;
      segments.pop();
    } else {
      segments.push(part);
    }
  }
  let resolved = segments.join("/");
  if (path.endsWith("/") || resolved === "") {
    resolved = resolved ? `${resolved}/README.md` : "README.md";
  }
  return resolved.endsWith(".md") ? resolved : null;
}

// Builds the tree from file contents keyed by path relative to intent/.
export function buildIntentDocs(files: Record<string, string>) {
  const docs = new Map<string, IntentDoc>();
  for (const [file, body] of Object.entries(files)) {
    const route = fileToRoute(file);
    const isBranch = file === "README.md" || file.endsWith("/README.md");
    const dir = dirOf(file);
    let parentFile: string | null;
    if (file === "README.md") parentFile = null;
    else if (isBranch) {
      const up = dirOf(dir);
      parentFile = up ? `${up}/README.md` : "README.md";
    } else parentFile = dir ? `${dir}/README.md` : "README.md";
    docs.set(route, {
      file,
      route,
      title: titleOf(body, file),
      body,
      parent:
        parentFile && parentFile in files ? fileToRoute(parentFile) : null,
      children: [],
    });
  }

  // Order each node's children by where the node first links to them, so
  // the navigation follows the tree's own reading order; unlinked children
  // go last, alphabetically.
  for (const doc of docs.values()) {
    const linkOrder = new Map<string, number>();
    for (const match of doc.body.matchAll(/\]\(([^)\s]+)\)/g)) {
      const target = resolveIntentFile(doc.file, match[1]);
      if (target && !linkOrder.has(fileToRoute(target))) {
        linkOrder.set(fileToRoute(target), match.index ?? 0);
      }
    }
    doc.children = [...docs.values()]
      .filter((child) => child.parent === doc.route && child !== doc)
      .map((child) => child.route)
      .sort((a, b) => {
        const posA = linkOrder.get(a) ?? Infinity;
        const posB = linkOrder.get(b) ?? Infinity;
        return posA === posB ? a.localeCompare(b) : posA - posB;
      });
  }
  return docs;
}

export const intentDocs = buildIntentDocs(
  Object.fromEntries(
    Object.entries(rawFiles).map(([path, body]) => [
      path.slice(GLOB_PREFIX.length),
      body,
    ]),
  ),
);
