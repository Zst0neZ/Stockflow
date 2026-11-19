-- Both keys share a Redis Cluster hash tag. Check both limits before incrementing either.
-- Windows start on the first admitted request and never extend on subsequent requests.
local retry = 0
for i = 1, 2 do
    local limit = tonumber(ARGV[(i - 1) * 2 + 1])
    local window = tonumber(ARGV[(i - 1) * 2 + 2])
    local count = tonumber(redis.call('GET', KEYS[i]) or '0')
    if count >= limit then
        local ttl = redis.call('PTTL', KEYS[i])
        if ttl < 0 then
            redis.call('PEXPIRE', KEYS[i], window)
            ttl = window
        end
        retry = math.max(retry, math.max(1, ttl))
    end
end
if retry > 0 then
    return {0, math.max(1, math.ceil(retry / 1000))}
end
for i = 1, 2 do
    local window = tonumber(ARGV[(i - 1) * 2 + 2])
    local count = redis.call('INCR', KEYS[i])
    if count == 1 or redis.call('PTTL', KEYS[i]) < 0 then
        redis.call('PEXPIRE', KEYS[i], window)
    end
end
return {1, 0}
