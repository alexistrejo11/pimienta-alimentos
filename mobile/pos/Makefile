# Daily Waydroid / ADB workflow for the Android POS.
# Run from mobile/pos. This file never changes Waydroid resolution.

SHELL := /bin/bash
.SHELLFLAGS := -eu -o pipefail -c
.DEFAULT_GOAL := help

POS_DIR := $(abspath $(dir $(lastword $(MAKEFILE_LIST))))
DEV := $(POS_DIR)/.make/waydroid-dev.sh

# Optional overrides:
#   make play WAYDROID_IP=192.168.240.112
#   make play ADB_TARGET=192.168.240.112:5555
#   make reverse PORT=8080
WAYDROID_IP ?=
ADB_TARGET ?=
ADB_PORT ?= 5555
PORT ?= 8080
PACKAGE ?= io.github.alexistrejo.pimienta.pos

export WAYDROID_IP ADB_TARGET ADB_PORT PORT PACKAGE POS_DIR

.PHONY: help init ui play run stop logs reverse status stop-gradle clean-aapt2 repair-build check-ui

help:
	@$(DEV) help

# Restart Weston and Waydroid, show the UI, and stay attached to this terminal.
init:
	@$(DEV) init

# Alias for init.
ui: init

# Bootstrap, compile, install, launch, and stay attached to this terminal.
play:
	@$(DEV) play

# Bootstrap, install the last debug APK, launch, and stay attached. No Gradle build.
run:
	@$(DEV) run

# Stop Weston and the Waydroid session. Needed if another terminal still holds them.
stop:
	@$(DEV) stop

logs:
	@$(DEV) logs

reverse:
	@$(DEV) reverse

status:
	@$(DEV) status

stop-gradle:
	@$(DEV) stop-gradle

clean-aapt2:
	@$(DEV) clean-aapt2

repair-build:
	@$(DEV) repair-build

check-ui:
	@$(DEV) check-ui
