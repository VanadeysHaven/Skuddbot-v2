#!/bin/bash
# Soft resets the daily bonus of every user: stops the bot, backs up the database, applies the reset and starts the bot again.
set -euo pipefail
cd "$(dirname "$0")"

bot=skuddbot_v2
database=skuddbot_v2_database
backup="backups/backup-before-daily-reset-$(date +%Y%m%d%H%M%S).sql"

if [ "$(sudo docker inspect --format="{{.State.Running}}" "$database")" != "true" ];
then
  echo "The database is not running, nothing has been changed."
  exit 1
fi

read -r -p "This soft resets the daily bonus of EVERY user and restarts the bot. Type 'yes' to continue: " answer
if [ "$answer" != "yes" ];
then
  echo "Cancelled, nothing has been changed."
  exit 1
fi

# The bot saves its cached stats when it shuts down, so it has to be stopped or it would overwrite the reset.
if [ "$(sudo docker inspect --format="{{.State.Running}}" "$bot" 2>/dev/null)" == "true" ];
then
  trap 'echo "Starting bot..."; sudo docker start "$bot" > /dev/null' EXIT
  echo "Shutting down bot and waiting for it to save..."
  sudo docker stop -t 120 "$bot" > /dev/null
fi

echo "Backing up database to $backup..."
mkdir -p backups
sudo docker exec "$database" sh -c 'export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"; exec mysqldump --single-transaction --routines -uroot "$MYSQL_DATABASE"' | sudo tee "$backup" > /dev/null
if ! sudo tail -n 1 "$backup" | grep -q "Dump completed";
then
  echo "The backup is incomplete, the reset has NOT been applied."
  exit 1
fi

echo "Applying reset..."
if ! sudo docker exec -i "$database" sh -c 'export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"; exec mysql --table -uroot "$MYSQL_DATABASE"' < database/soft-reset-daily-bonus.sql;
then
  echo "The reset failed and has been rolled back. Backup: $backup"
  exit 1
fi

echo "Done! Backup: $backup"
