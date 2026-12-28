# 压图片和视频的小服务。第一段编译，第二段只有编译好的程序（几 MB）和 ffmpeg、vips、gif2webp
FROM golang:1.25-alpine AS build
WORKDIR /src
COPY go.mod *.go ./
RUN CGO_ENABLED=0 go build -trimpath -ldflags="-s -w" -o /out/media . && CGO_ENABLED=0 go test -c -o /out/media.test .

FROM alpine:3.24 AS media
RUN apk add --no-cache ffmpeg vips-tools libwebp-tools \
  && addgroup -S -g 10002 media && adduser -S -D -H -u 10002 -G media -s /sbin/nologin media
COPY --from=build /out/media /usr/local/bin/media
USER 10002:10002
ENTRYPOINT ["media"]

# 平时不构建。docker build --target test -t gforo-media-test . 然后 docker run --rm gforo-media-test
FROM media AS test
COPY --from=build /out/media.test /usr/local/bin/media.test
ENTRYPOINT ["media.test", "-test.v"]

FROM media
