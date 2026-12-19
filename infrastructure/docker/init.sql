\getenv url_password URL_PASSWORD
\getenv analytics_password ANALYTICS_PASSWORD
CREATE ROLE shortener LOGIN PASSWORD :'url_password';
CREATE ROLE analytics LOGIN PASSWORD :'analytics_password';
CREATE SCHEMA shortener AUTHORIZATION shortener;
CREATE SCHEMA analytics AUTHORIZATION analytics;
