#!/bin/bash
# Host-mounted Node 22 + npm pi package for container eval.
export PATH="/opt/node/bin:${PATH}"
exec /opt/pi-pkg/node_modules/.bin/pi "$@"
