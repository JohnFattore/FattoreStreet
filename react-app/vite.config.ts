import { defineConfig, searchForWorkspaceRoot } from "vite";
import react from "@vitejs/plugin-react-swc";

// https://vitejs.dev/config/
export default defineConfig({
  plugins: [react()],
  build: {
    outDir: "../nginx/dist",
  },
  server: {
    fs: {
      // The /intent pages bundle the repo-root intent/ tree, which sits
      // outside this project; let the dev server read it.
      allow: [searchForWorkspaceRoot(process.cwd()), "../intent"],
    },
  },
});
