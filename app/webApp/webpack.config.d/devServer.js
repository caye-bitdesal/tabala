// Enable SPA client-side routes (e.g. /calendari) and avoid colliding with Ktor on port 8080.
if (config.devServer) {
    config.devServer.historyApiFallback = true;
    config.devServer.host = "localhost";
    config.devServer.port = config.devServer.port || 8081;
}
