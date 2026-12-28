package main

import (
	"crypto/rand"
	"encoding/base64"
	"encoding/json"
	"strconv"
	"time"
)

// 排的队在 Redis 里，后端那一头见 MediaQueue.java：
//
//	media:queue     等着的，分数是 先后 × 10^13 + 排进来的时间，小的先办
//	media:doing     正在办的，分数是最晚什么时候要再报一次到。过了时间没报到，就当是突然停了，重新排
//	media:job:<key> 这一件的内容：body lane phase tries token percent
//	media:alive     有它就是有人在干活，30 秒不更新就没了
//	media:bell      有新的就响一下，免得一直来问
//	events:media-done 办好了的，交给后端记进数据库
//
// 数据库才是准的：Redis 里的全丢了，后端过一会儿会重新排。
type queue struct {
	redis *redisClient
	bell  *redisClient // 等铃声会占住一条连接，单独用一条
}

// lane 是先后。新传的图片和视频的封面最先，压视频其次，以前的旧文件最后。
type lane int

const (
	quick lane = iota
	slow
	older
)

const (
	leaseTime = 60 * time.Second
	laneSize  = 1e13
)

type job struct {
	Key     string `json:"-"`
	Token   string `json:"-"`
	Tries   int    `json:"-"`
	Phase   string `json:"-"`
	Lane    lane   `json:"-"`
	Video   bool   `json:"video"`
	Quality string `json:"quality"`
	MaxSide int    `json:"maxSide"`
	// 图片摆正以后的宽高，视频没有
	Width  int `json:"width"`
	Height int `json:"height"`
}

// report 是交给后端的话。Type：LOOK 看过了，LIGHT 有更轻的一份，KEPT 原来的就很好，FAILED 没办成。
type report struct {
	Type     string `json:"type"`
	Key      string `json:"key"`
	Token    string `json:"token"`
	Note     string `json:"note,omitempty"`
	Mime     string `json:"mime,omitempty"`
	Width    int    `json:"width,omitempty"`
	Height   int    `json:"height,omitempty"`
	Seconds  int    `json:"seconds,omitempty"`
	Poster   bool   `json:"poster"`
	Playable bool   `json:"playable"`
}

const takeScript = `
local time = redis.call('TIME')
local now = time[1] * 1000 + math.floor(time[2] / 1000)
for _, key in ipairs(redis.call('ZRANGEBYSCORE', KEYS[2], '-inf', now)) do
  redis.call('ZREM', KEYS[2], key)
  local lane = redis.call('HGET', 'media:job:' .. key, 'lane')
  if lane then redis.call('ZADD', KEYS[1], lane * 1e13 + now, key) end
end
while true do
  local key = redis.call('ZRANGEBYSCORE', KEYS[1], ARGV[3], ARGV[4], 'LIMIT', 0, 1)[1]
  if not key then return false end
  redis.call('ZREM', KEYS[1], key)
  local name = 'media:job:' .. key
  local body = redis.call('HGET', name, 'body')
  if body then
    redis.call('ZADD', KEYS[2], now + ARGV[2], key)
    redis.call('HSET', name, 'token', ARGV[1], 'percent', '0')
    return {key, body, redis.call('HINCRBY', name, 'tries', 1), redis.call('HGET', name, 'phase') or '', redis.call('HGET', name, 'lane')}
  end
end`

// 报到。回答 0 就是不用办了：文件删了，或者已经交给别人了
const keepScript = `
local name = 'media:job:' .. ARGV[1]
if redis.call('HGET', name, 'token') ~= ARGV[2] then return 0 end
local time = redis.call('TIME')
redis.call('ZADD', KEYS[1], time[1] * 1000 + ARGV[3], ARGV[1])
redis.call('HSET', name, 'percent', ARGV[4])
return 1`

// 一次办完：告诉后端、从正在办的里划掉。ARGV[4] 有字，就是还有下一步，换一条队接着排
const doneScript = `
local name = 'media:job:' .. ARGV[1]
if redis.call('HGET', name, 'token') ~= ARGV[2] then return 0 end
if ARGV[3] ~= '' then redis.call('XADD', KEYS[3], 'MAXLEN', '~', 100000, '*', 'key', ARGV[1], 'body', ARGV[3]) end
redis.call('ZREM', KEYS[2], ARGV[1])
if ARGV[4] == '' then
  redis.call('DEL', name)
else
  local time = redis.call('TIME')
  redis.call('HSET', name, 'phase', ARGV[4], 'lane', ARGV[5], 'tries', 0, 'token', '')
  redis.call('ZADD', KEYS[1], ARGV[5] * 1e13 + time[1] * 1000, ARGV[1])
  redis.call('LPUSH', 'media:bell', '1')
  redis.call('LTRIM', 'media:bell', 0, 0)
end
return 1`

// 还回去。ARGV[3] 是 0 就不算试过一次
const backScript = `
local name = 'media:job:' .. ARGV[1]
if redis.call('HGET', name, 'token') ~= ARGV[2] then return 0 end
redis.call('HSET', name, 'token', '')
redis.call('ZREM', KEYS[2], ARGV[1])
local time = redis.call('TIME')
if ARGV[3] == '0' then redis.call('HINCRBY', name, 'tries', -1) end
redis.call('ZADD', KEYS[1], redis.call('HGET', name, 'lane') * 1e13 + time[1] * 1000, ARGV[1])
return 1`

func (q *queue) eval(script string, args ...string) (any, error) {
	return q.redis.do(0, append([]string{"EVAL", script, "3", "media:queue", "media:doing", "events:media-done"}, args...)...)
}

// take 从 from 到 to 这几条队里领一件，没有就是 nil。
func (q *queue) take(from, to lane) (*job, error) {
	token := newToken()
	reply, err := q.eval(takeScript, token, millis(leaseTime), number(float64(from)*laneSize), number(float64(to+1)*laneSize-1))
	list, _ := reply.([]any)
	if err != nil || len(list) != 5 {
		return nil, err
	}
	j := &job{Token: token}
	j.Key, _ = list[0].(string)
	body, _ := list[1].(string)
	tries, _ := list[2].(int64)
	j.Tries = int(tries)
	j.Phase, _ = list[3].(string)
	in, _ := list[4].(string)
	n, _ := strconv.Atoi(in)
	j.Lane = lane(n)
	if err := json.Unmarshal([]byte(body), j); err != nil {
		return j, err
	}
	return j, nil
}

func (q *queue) keep(j *job, percent int) (bool, error) {
	reply, err := q.redis.do(0, "EVAL", keepScript, "1", "media:doing", j.Key, j.Token, millis(leaseTime), strconv.Itoa(percent))
	return reply == int64(1), err
}

// done 报告结果。next 不空，就是换到 to 这条队，接着办下一步。
func (q *queue) done(j *job, r *report, next string, to lane) (bool, error) {
	body := ""
	if r != nil {
		r.Key, r.Token = j.Key, j.Token
		event, err := json.Marshal(map[string]any{
			"eventId": j.Key + "." + j.Token + "." + r.Type, "eventType": r.Type, "timestamp": time.Now().UnixMilli(), "payload": r,
		})
		if err != nil {
			return false, err
		}
		body = string(event)
	}
	reply, err := q.eval(doneScript, j.Key, j.Token, body, next, strconv.Itoa(int(to)))
	return reply == int64(1), err
}

func (q *queue) back(j *job, tried bool) error {
	counted := "0"
	if tried {
		counted = "1"
	}
	_, err := q.eval(backScript, j.Key, j.Token, counted)
	return err
}

// alive 让后台知道有人在干活。problem 是干不了的原因，空的就是一切都好。
func (q *queue) alive(problem string) error {
	body, _ := json.Marshal(map[string]string{"problem": problem})
	_, err := q.redis.do(0, "SET", "media:alive", string(body), "EX", "30")
	return err
}

// wait 等到有新的，或者过了 most 这么久。
func (q *queue) wait(most time.Duration) error {
	_, err := q.bell.do(most, "BLPOP", "media:bell", strconv.Itoa(int(most.Seconds())))
	return err
}

func newToken() string {
	raw := make([]byte, 6)
	rand.Read(raw)
	return base64.RawURLEncoding.EncodeToString(raw)
}

func millis(d time.Duration) string { return strconv.FormatInt(d.Milliseconds(), 10) }
func number(n float64) string       { return strconv.FormatFloat(n, 'f', 0, 64) }
