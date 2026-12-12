// vite.config.ts
import { defineConfig, loadEnv } from "file:///Users/dev/Library/Mobile%20Documents/com%7Eapple%7ECloudDocs/Projects/interview-guide/frontend/node_modules/.pnpm/vite@5.4.21_@types+node@25.5.2_lightningcss@1.30.2/node_modules/vite/dist/node/index.js";
import react from "file:///Users/dev/Library/Mobile%20Documents/com%7Eapple%7ECloudDocs/Projects/interview-guide/frontend/node_modules/.pnpm/@vitejs+plugin-react@4.7.0_vite@5.4.21_@types+node@25.5.2_lightningcss@1.30.2_/node_modules/@vitejs/plugin-react/dist/index.js";
import wasm from "file:///Users/dev/Library/Mobile%20Documents/com%7Eapple%7ECloudDocs/Projects/interview-guide/frontend/node_modules/.pnpm/vite-plugin-wasm@3.6.0_vite@5.4.21_@types+node@25.5.2_lightningcss@1.30.2_/node_modules/vite-plugin-wasm/exports/import.mjs";
import topLevelAwait from "file:///Users/dev/Library/Mobile%20Documents/com%7Eapple%7ECloudDocs/Projects/interview-guide/frontend/node_modules/.pnpm/vite-plugin-top-level-await@1.6.0_rollup@4.54.0_vite@5.4.21_@types+node@25.5.2_lightningcss@1.30.2_/node_modules/vite-plugin-top-level-await/exports/import.mjs";
var vite_config_default = defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), "");
  const apiProxyTarget = env.VITE_API_PROXY_TARGET || "http://localhost:8080";
  return {
    plugins: [
      wasm(),
      topLevelAwait(),
      react()
    ],
    build: {
      rollupOptions: {
        output: {
          manualChunks: {
            "react-vendor": ["react", "react-dom", "react-router-dom"],
            "ui-vendor": ["framer-motion", "lucide-react"],
            "syntax-highlighter": ["react-syntax-highlighter"]
          }
        }
      }
    },
    server: {
      host: "0.0.0.0",
      port: 5173,
      proxy: {
        "/ws": {
          target: apiProxyTarget,
          ws: true,
          changeOrigin: false
        },
        "/api": {
          target: apiProxyTarget,
          // 保留浏览器的 Host，与 Origin 一致，避免同源上传被后端误判为跨域。
          changeOrigin: false,
          configure(proxy) {
            proxy.on("error", (_error, _request, response) => {
              if (!response || !("writeHead" in response) || response.headersSent || response.writableEnded) return;
              response.writeHead(503, { "Content-Type": "application/json; charset=utf-8" });
              response.end(JSON.stringify({
                code: 503,
                message: "\u65E0\u6CD5\u8FDE\u63A5\u540E\u7AEF\u670D\u52A1\uFF0C\u8BF7\u786E\u8BA4\u540E\u7AEF\u5DF2\u542F\u52A8\u540E\u91CD\u8BD5",
                data: null
              }));
            });
          }
        }
      },
      // 忽略 @ricky0123/vad-web 的 sourcemap 警告
      sourcemapIgnoreList: (relativeSourcePath) => {
        return relativeSourcePath.includes("node_modules/.pnpm/@ricky0123+vad-web");
      }
    },
    optimizeDeps: {
      // No need to optimize vad-web since we load it via script tag
    }
  };
});
export {
  vite_config_default as default
};
//# sourceMappingURL=data:application/json;base64,ewogICJ2ZXJzaW9uIjogMywKICAic291cmNlcyI6IFsidml0ZS5jb25maWcudHMiXSwKICAic291cmNlc0NvbnRlbnQiOiBbImNvbnN0IF9fdml0ZV9pbmplY3RlZF9vcmlnaW5hbF9kaXJuYW1lID0gXCIvVXNlcnMvZGV2L0xpYnJhcnkvTW9iaWxlIERvY3VtZW50cy9jb21+YXBwbGV+Q2xvdWREb2NzL1Byb2plY3RzL2ludGVydmlldy1ndWlkZS9mcm9udGVuZFwiO2NvbnN0IF9fdml0ZV9pbmplY3RlZF9vcmlnaW5hbF9maWxlbmFtZSA9IFwiL1VzZXJzL2Rldi9MaWJyYXJ5L01vYmlsZSBEb2N1bWVudHMvY29tfmFwcGxlfkNsb3VkRG9jcy9Qcm9qZWN0cy9pbnRlcnZpZXctZ3VpZGUvZnJvbnRlbmQvdml0ZS5jb25maWcudHNcIjtjb25zdCBfX3ZpdGVfaW5qZWN0ZWRfb3JpZ2luYWxfaW1wb3J0X21ldGFfdXJsID0gXCJmaWxlOi8vL1VzZXJzL2Rldi9MaWJyYXJ5L01vYmlsZSUyMERvY3VtZW50cy9jb20lN0VhcHBsZSU3RUNsb3VkRG9jcy9Qcm9qZWN0cy9pbnRlcnZpZXctZ3VpZGUvZnJvbnRlbmQvdml0ZS5jb25maWcudHNcIjtpbXBvcnQge2RlZmluZUNvbmZpZywgbG9hZEVudn0gZnJvbSAndml0ZSdcbmltcG9ydCByZWFjdCBmcm9tICdAdml0ZWpzL3BsdWdpbi1yZWFjdCdcbmltcG9ydCB3YXNtIGZyb20gJ3ZpdGUtcGx1Z2luLXdhc20nXG5pbXBvcnQgdG9wTGV2ZWxBd2FpdCBmcm9tICd2aXRlLXBsdWdpbi10b3AtbGV2ZWwtYXdhaXQnXG5cbi8vIGh0dHBzOi8vdml0ZWpzLmRldi9jb25maWcvXG5leHBvcnQgZGVmYXVsdCBkZWZpbmVDb25maWcoKHsgbW9kZSB9KSA9PiB7XG4gIGNvbnN0IGVudiA9IGxvYWRFbnYobW9kZSwgcHJvY2Vzcy5jd2QoKSwgJycpXG4gIGNvbnN0IGFwaVByb3h5VGFyZ2V0ID0gZW52LlZJVEVfQVBJX1BST1hZX1RBUkdFVCB8fCAnaHR0cDovL2xvY2FsaG9zdDo4MDgwJ1xuXG4gIHJldHVybiB7XG4gICAgcGx1Z2luczogW1xuICAgICAgd2FzbSgpLFxuICAgICAgdG9wTGV2ZWxBd2FpdCgpLFxuICAgICAgcmVhY3QoKSxcbiAgICBdLFxuICAgIGJ1aWxkOiB7XG4gICAgICByb2xsdXBPcHRpb25zOiB7XG4gICAgICAgIG91dHB1dDoge1xuICAgICAgICAgIG1hbnVhbENodW5rczoge1xuICAgICAgICAgICAgJ3JlYWN0LXZlbmRvcic6IFsncmVhY3QnLCAncmVhY3QtZG9tJywgJ3JlYWN0LXJvdXRlci1kb20nXSxcbiAgICAgICAgICAgICd1aS12ZW5kb3InOiBbJ2ZyYW1lci1tb3Rpb24nLCAnbHVjaWRlLXJlYWN0J10sXG4gICAgICAgICAgICAnc3ludGF4LWhpZ2hsaWdodGVyJzogWydyZWFjdC1zeW50YXgtaGlnaGxpZ2h0ZXInXSxcbiAgICAgICAgICB9LFxuICAgICAgICB9LFxuICAgICAgfSxcbiAgICB9LFxuICAgIHNlcnZlcjoge1xuICAgICAgaG9zdDogJzAuMC4wLjAnLFxuICAgICAgcG9ydDogNTE3MyxcbiAgICAgIHByb3h5OiB7XG4gICAgICAgICcvd3MnOiB7XG4gICAgICAgICAgdGFyZ2V0OiBhcGlQcm94eVRhcmdldCxcbiAgICAgICAgICB3czogdHJ1ZSxcbiAgICAgICAgICBjaGFuZ2VPcmlnaW46IGZhbHNlLFxuICAgICAgICB9LFxuICAgICAgICAnL2FwaSc6IHtcbiAgICAgICAgICB0YXJnZXQ6IGFwaVByb3h5VGFyZ2V0LFxuICAgICAgICAgIC8vIFx1NEZERFx1NzU1OVx1NkQ0Rlx1ODlDOFx1NTY2OFx1NzY4NCBIb3N0XHVGRjBDXHU0RTBFIE9yaWdpbiBcdTRFMDBcdTgxRjRcdUZGMENcdTkwN0ZcdTUxNERcdTU0MENcdTZFOTBcdTRFMEFcdTRGMjBcdTg4QUJcdTU0MEVcdTdBRUZcdThCRUZcdTUyMjRcdTRFM0FcdThERThcdTU3REZcdTMwMDJcbiAgICAgICAgICBjaGFuZ2VPcmlnaW46IGZhbHNlLFxuICAgICAgICAgIGNvbmZpZ3VyZShwcm94eSkge1xuICAgICAgICAgICAgcHJveHkub24oJ2Vycm9yJywgKF9lcnJvciwgX3JlcXVlc3QsIHJlc3BvbnNlKSA9PiB7XG4gICAgICAgICAgICAgIGlmICghcmVzcG9uc2UgfHwgISgnd3JpdGVIZWFkJyBpbiByZXNwb25zZSkgfHwgcmVzcG9uc2UuaGVhZGVyc1NlbnQgfHwgcmVzcG9uc2Uud3JpdGFibGVFbmRlZCkgcmV0dXJuO1xuICAgICAgICAgICAgICByZXNwb25zZS53cml0ZUhlYWQoNTAzLCB7ICdDb250ZW50LVR5cGUnOiAnYXBwbGljYXRpb24vanNvbjsgY2hhcnNldD11dGYtOCcgfSk7XG4gICAgICAgICAgICAgIHJlc3BvbnNlLmVuZChKU09OLnN0cmluZ2lmeSh7XG4gICAgICAgICAgICAgICAgY29kZTogNTAzLFxuICAgICAgICAgICAgICAgIG1lc3NhZ2U6ICdcdTY1RTBcdTZDRDVcdThGREVcdTYzQTVcdTU0MEVcdTdBRUZcdTY3MERcdTUyQTFcdUZGMENcdThCRjdcdTc4NkVcdThCQTRcdTU0MEVcdTdBRUZcdTVERjJcdTU0MkZcdTUyQThcdTU0MEVcdTkxQ0RcdThCRDUnLFxuICAgICAgICAgICAgICAgIGRhdGE6IG51bGwsXG4gICAgICAgICAgICAgIH0pKTtcbiAgICAgICAgICAgIH0pO1xuICAgICAgICAgIH0sXG4gICAgICAgIH0sXG4gICAgICB9LFxuICAgICAgLy8gXHU1RkZEXHU3NTY1IEByaWNreTAxMjMvdmFkLXdlYiBcdTc2ODQgc291cmNlbWFwIFx1OEI2Nlx1NTQ0QVxuICAgICAgc291cmNlbWFwSWdub3JlTGlzdDogKHJlbGF0aXZlU291cmNlUGF0aCkgPT4ge1xuICAgICAgICByZXR1cm4gcmVsYXRpdmVTb3VyY2VQYXRoLmluY2x1ZGVzKCdub2RlX21vZHVsZXMvLnBucG0vQHJpY2t5MDEyMyt2YWQtd2ViJyk7XG4gICAgICB9LFxuICAgIH0sXG4gICAgb3B0aW1pemVEZXBzOiB7XG4gICAgICAvLyBObyBuZWVkIHRvIG9wdGltaXplIHZhZC13ZWIgc2luY2Ugd2UgbG9hZCBpdCB2aWEgc2NyaXB0IHRhZ1xuICAgIH0sXG4gIH1cbn0pO1xuIl0sCiAgIm1hcHBpbmdzIjogIjtBQUFtYyxTQUFRLGNBQWMsZUFBYztBQUN2ZSxPQUFPLFdBQVc7QUFDbEIsT0FBTyxVQUFVO0FBQ2pCLE9BQU8sbUJBQW1CO0FBRzFCLElBQU8sc0JBQVEsYUFBYSxDQUFDLEVBQUUsS0FBSyxNQUFNO0FBQ3hDLFFBQU0sTUFBTSxRQUFRLE1BQU0sUUFBUSxJQUFJLEdBQUcsRUFBRTtBQUMzQyxRQUFNLGlCQUFpQixJQUFJLHlCQUF5QjtBQUVwRCxTQUFPO0FBQUEsSUFDTCxTQUFTO0FBQUEsTUFDUCxLQUFLO0FBQUEsTUFDTCxjQUFjO0FBQUEsTUFDZCxNQUFNO0FBQUEsSUFDUjtBQUFBLElBQ0EsT0FBTztBQUFBLE1BQ0wsZUFBZTtBQUFBLFFBQ2IsUUFBUTtBQUFBLFVBQ04sY0FBYztBQUFBLFlBQ1osZ0JBQWdCLENBQUMsU0FBUyxhQUFhLGtCQUFrQjtBQUFBLFlBQ3pELGFBQWEsQ0FBQyxpQkFBaUIsY0FBYztBQUFBLFlBQzdDLHNCQUFzQixDQUFDLDBCQUEwQjtBQUFBLFVBQ25EO0FBQUEsUUFDRjtBQUFBLE1BQ0Y7QUFBQSxJQUNGO0FBQUEsSUFDQSxRQUFRO0FBQUEsTUFDTixNQUFNO0FBQUEsTUFDTixNQUFNO0FBQUEsTUFDTixPQUFPO0FBQUEsUUFDTCxPQUFPO0FBQUEsVUFDTCxRQUFRO0FBQUEsVUFDUixJQUFJO0FBQUEsVUFDSixjQUFjO0FBQUEsUUFDaEI7QUFBQSxRQUNBLFFBQVE7QUFBQSxVQUNOLFFBQVE7QUFBQTtBQUFBLFVBRVIsY0FBYztBQUFBLFVBQ2QsVUFBVSxPQUFPO0FBQ2Ysa0JBQU0sR0FBRyxTQUFTLENBQUMsUUFBUSxVQUFVLGFBQWE7QUFDaEQsa0JBQUksQ0FBQyxZQUFZLEVBQUUsZUFBZSxhQUFhLFNBQVMsZUFBZSxTQUFTLGNBQWU7QUFDL0YsdUJBQVMsVUFBVSxLQUFLLEVBQUUsZ0JBQWdCLGtDQUFrQyxDQUFDO0FBQzdFLHVCQUFTLElBQUksS0FBSyxVQUFVO0FBQUEsZ0JBQzFCLE1BQU07QUFBQSxnQkFDTixTQUFTO0FBQUEsZ0JBQ1QsTUFBTTtBQUFBLGNBQ1IsQ0FBQyxDQUFDO0FBQUEsWUFDSixDQUFDO0FBQUEsVUFDSDtBQUFBLFFBQ0Y7QUFBQSxNQUNGO0FBQUE7QUFBQSxNQUVBLHFCQUFxQixDQUFDLHVCQUF1QjtBQUMzQyxlQUFPLG1CQUFtQixTQUFTLHVDQUF1QztBQUFBLE1BQzVFO0FBQUEsSUFDRjtBQUFBLElBQ0EsY0FBYztBQUFBO0FBQUEsSUFFZDtBQUFBLEVBQ0Y7QUFDRixDQUFDOyIsCiAgIm5hbWVzIjogW10KfQo=
