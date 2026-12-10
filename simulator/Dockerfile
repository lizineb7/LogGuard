# Traffic and attack generator: bash scripts that send HTTP requests with curl.
# It is a load generator, not an application. Use it ONLY against this lab.
# Build context = repository root.
FROM alpine:3.20
RUN apk add --no-cache bash curl
COPY simulator/ /sim/
# Remove Windows line endings (CRLF) in case Git added them, and make the scripts executable.
RUN sed -i 's/\r$//' /sim/*.sh /sim/scenarios/*.sh && chmod +x /sim/*.sh /sim/scenarios/*.sh
# docker compose run --rm --no-deps simulator <scenario> [arguments]
ENTRYPOINT ["/sim/run.sh"]
CMD ["normal"]
