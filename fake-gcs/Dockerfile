FROM fsouza/fake-gcs-server:latest
COPY data /data
EXPOSE 4443
ENTRYPOINT ["/bin/fake-gcs-server", "-scheme", "http", "-port", "4443", "-data", "/data"]
