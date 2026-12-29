# Soft resets the daily bonus of every user. Run this through soft-reset-daily-bonus.sh, which stops the bot and makes a backup first.
# Either everything is applied or nothing is.

start transaction;

# Clearing a stat sets it back to its default:
# - daily_last_claim: pauses the claim schedule, no missed days are counted until the next claim.
# - daily_multiplier: the bot initializes it again on the next claim, using the longest streak and the cap of the server.
# - daily_days_paused: removes all frozen days.
delete uhs from user_has_stats uhs join stats s on uhs.stat_id = s.id
where s.stat_name in ('daily_last_claim', 'daily_multiplier', 'daily_days_paused');
select row_count() as stats_cleared;

# Current streak = longest streak. Values equal to the default have no row, so rows may have to be created.
insert into user_has_stats (stat_id, user_id, stat_value)
select reset_stat_id, reset_user_id, new_value from (
    select target.id as reset_stat_id, longest.user_id as reset_user_id, longest.stat_value as new_value
    from user_has_stats longest
    join stats s on longest.stat_id = s.id and s.stat_name='daily_longest_streak'
    join stats target on target.stat_name='daily_current_streak'
    where cast(longest.stat_value as signed) > 0
) as resets
on duplicate key update stat_value=values(stat_value);

select count(*) as streaks_restored
from user_has_stats uhs join stats s on uhs.stat_id = s.id
where s.stat_name='daily_longest_streak' and cast(uhs.stat_value as signed) > 0;

commit;
