// Enable SPA client-side routes (e.g. /calendari) and avoid colliding with Ktor on port 8080.
// Proxy /api to the Ktor server so the browser is same-origin (localhost:8081) and mux_refresh
// cookies (Path=/api/v1/auth) work in dev without cross-port cookie issues.
if (config.devServer) {
    config.devServer.historyApiFallback = true;
    config.devServer.host = "localhost";
    config.devServer.port = config.devServer.port || 8081;
    config.devServer.proxy = [
        {
            context: ["/api"],
            target: "http://127.0.0.1:8080",
            secure: false,
        },
    ];
}
