<p align="center">
  <img src="assets/banner.png" alt="GlacedQueue" width="100%">
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Minecraft-1.7%2B-7DD3FC?style=flat-square" alt="Minecraft 1.7+">
  <img src="https://img.shields.io/badge/Spigot%20%7C%20Paper%20%7C%20Folia-supported-7DD3FC?style=flat-square" alt="Spigot, Paper and Folia">
  <img src="https://img.shields.io/badge/Java-8%2B-7DD3FC?style=flat-square" alt="Java 8+">
  <img src="https://img.shields.io/badge/License-GPL--3.0-7DD3FC?style=flat-square" alt="GPL-3.0">
</p>

**GlacedQueue** is a distributed cross-server queue system for Minecraft networks. Every server shares the same queues through Redis: players wait in the lobbies, and the destination servers pull them in as soon as they have room. The same jar runs everywhere, and one setting decides whether a server is a lobby or a destination.

## Features

**Queues**
- Queue for a single server or for a group of servers
- Balancing that sends players to the group member with the most free slots
- Position and estimated wait shown in the action bar
- Previous position restored after a disconnect, within a grace period
- Automatic connection retries while a destination is not ready yet

**Priorities**
- Priority levels tied to permissions, first come first served within each level
- Instant skip with a permission or with skip tokens
- Aging, so players without a rank are never stuck forever
- Limit on the number of simultaneous queues, raised with a permission

**Network tools**
- Pause, resume and clear any queue in game
- Autoscale hook: an event and an optional webhook when a queue stays long
- Read-only JSON endpoint for dashboards and bots
- PlaceholderAPI placeholders

**For developers**
- A small API and four events, see [API](#api)

## Requirements

- Java 8 or newer
- Spigot, Paper or Folia 1.7 or newer
- A Redis server reachable by every server
- A BungeeCord compatible proxy (BungeeCord, or Velocity with the BungeeCord plugin channel enabled)

Optional plugins:

| Plugin | Adds |
| --- | --- |
| [PlaceholderAPI](https://www.spigotmc.org/resources/6245/) | Queue placeholders |

## Installation

1. Download `GlacedQueue-<version>.jar` and put it in the `plugins` folder of every lobby and destination server.
2. Start each server once. The config is created in `plugins/GlacedQueue`.
3. Set `server-id` to the name the server has in your proxy, and point `redis` to the same instance everywhere.
4. Set `is-hub` to `true` on lobbies and `false` on destination servers.
5. Restart, then run `/queue <server>` from a lobby.

## Commands

### Players

| Command | Description |
| --- | --- |
| `/queue <server\|group>` | Join a queue |
| `/queue list` | Show your queues |
| `/queue eta <server\|group>` | Estimated wait |
| `/queue leave <server\|group>` | Leave a queue |
| `/leavequeue [server\|group]` | Leave one queue, or all of them |

### Staff

| Command | Description |
| --- | --- |
| `/queueadmin pause <server\|group>` | Pause a queue |
| `/queueadmin resume <server\|group>` | Resume a paused queue |
| `/queueadmin clear <server\|group>` | Remove everyone from a queue |
| `/queueadmin list` | Show queues and their sizes |
| `/queueadmin skiptoken <player> [amount]` | Give skip tokens |
| `/queueadmin reload` | Reload config, priorities and groups |

Aliases: `/queue` is also `/coda`, `/joinqueue` and `/jq`; `/leavequeue` is also `/lq` and `/unqueue`; `/queueadmin` is also `/qadmin` and `/qa`.

## Permissions

| Permission | Default | Description |
| --- | --- | --- |
| `glacedqueue.admin` | op | Staff commands |
| `glacedqueue.skip` | false | Skip to the front of the queue |
| `glacedqueue.vip` | false | Higher limit of simultaneous queues |
| `glacedqueue.priority.staff` | false | Staff priority |
| `glacedqueue.priority.mvp` | false | MVP priority |
| `glacedqueue.priority.vip` | false | VIP priority |

## Placeholders

| Placeholder | Value |
| --- | --- |
| `%glacedqueue_position_<server>%` | Position in the queue |
| `%glacedqueue_size_<server>%` | Players in the queue |
| `%glacedqueue_eta_<server>%` | Estimated wait in seconds |
| `%glacedqueue_etamax_<server>%` | Pessimistic estimate in seconds |
| `%glacedqueue_inqueue_<server>%` | `true` or `false` |
| `%glacedqueue_queues%` | Your active queues |
| `%glacedqueue_servers%` | Online servers |

## Configuration

`plugins/GlacedQueue/config.yml` is commented. The main settings:

| Section | What it controls |
| --- | --- |
| `server-id`, `is-hub` | Identity and role of the server |
| `redis` | Connection to Redis |
| `groups` | Servers grouped under one queue |
| `settings` | Processing speed, rejoin grace period, estimates |
| `transfer` | Connection retries |
| `priority`, `aging` | Priority levels and aging |
| `skip`, `limits` | Skips and queue limits |
| `autoscale` | Threshold and webhook |
| `http` | JSON endpoint (`GET /queues`) |
| `actionbar`, `messages` | Texts shown to players |

## API

```java
QueueAPI.addToQueue(player, "bedwars");

int position = QueueAPI.getPosition(player.getUniqueId(), "bedwars");
long eta = QueueAPI.getEtaSeconds(player.getUniqueId(), "bedwars");
```

Events: `QueueJoinEvent`, `QueueLeaveEvent`, `QueueProcessEvent` and `QueueScaleEvent`.

## Building

```
mvn package
```

The jar is in `target/GlacedQueue-<version>.jar`, with its libraries inside.

## License

GlacedQueue is released under the GNU GPL v3.
