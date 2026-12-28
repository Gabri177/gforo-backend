package main

import (
	"bufio"
	"errors"
	"fmt"
	"io"
	"net"
	"strconv"
	"sync"
	"time"
)

// redisClient 只会这里用得到的一点点 Redis：发一条命令，等一个回答。断了下次自己重连。
// 自己写这一百行，就不用装任何别的库，构建时也不用上网下载。
type redisClient struct {
	addr, user, password string
	db                   int

	mu   sync.Mutex
	conn net.Conn
	in   *bufio.Reader
}

// redisError 是 Redis 自己说不行（权限、命令写错），和断线不一样，重连也没用。
type redisError string

func (e redisError) Error() string { return "redis: " + string(e) }

const (
	redisTimeout = 10 * time.Second
	maxReply     = 1 << 20
)

// do 发一条命令。回答是 nil、int64、string 或 []any。
func (r *redisClient) do(wait time.Duration, args ...string) (any, error) {
	r.mu.Lock()
	defer r.mu.Unlock()
	if r.conn == nil {
		if err := r.dial(); err != nil {
			r.drop()
			return nil, err
		}
	}
	reply, err := r.send(wait+redisTimeout, args...)
	var said redisError
	if err != nil && !errors.As(err, &said) {
		r.drop()
	}
	return reply, err
}

func (r *redisClient) dial() (err error) {
	if r.conn, err = net.DialTimeout("tcp", r.addr, redisTimeout); err != nil {
		return err
	}
	r.in = bufio.NewReader(r.conn)
	if r.password != "" {
		login := []string{"AUTH", r.password}
		if r.user != "" {
			login = []string{"AUTH", r.user, r.password}
		}
		if _, err = r.send(redisTimeout, login...); err != nil {
			return err
		}
	}
	if r.db != 0 {
		_, err = r.send(redisTimeout, "SELECT", strconv.Itoa(r.db))
	}
	return err
}

func (r *redisClient) drop() {
	if r.conn != nil {
		r.conn.Close()
		r.conn = nil
	}
}

func (r *redisClient) send(timeout time.Duration, args ...string) (any, error) {
	r.conn.SetDeadline(time.Now().Add(timeout))
	out := bufio.NewWriter(r.conn)
	fmt.Fprintf(out, "*%d\r\n", len(args))
	for _, arg := range args {
		fmt.Fprintf(out, "$%d\r\n%s\r\n", len(arg), arg)
	}
	if err := out.Flush(); err != nil {
		return nil, err
	}
	return readReply(r.in)
}

func readReply(in *bufio.Reader) (any, error) {
	line, err := in.ReadString('\n')
	if err != nil {
		return nil, err
	}
	if len(line) < 3 {
		return nil, fmt.Errorf("redis: 看不懂的回答 %q", line)
	}
	kind, text := line[0], line[1:len(line)-2]
	switch kind {
	case '+':
		return text, nil
	case '-':
		return nil, redisError(text)
	}
	n, err := strconv.ParseInt(text, 10, 64)
	if err != nil {
		return nil, fmt.Errorf("redis: 看不懂的回答 %q", line)
	}
	switch {
	case kind == ':':
		return n, nil
	case n < 0:
		return nil, nil
	case n > maxReply:
		return nil, fmt.Errorf("redis: 回答太长 %d", n)
	case kind == '$':
		data := make([]byte, n+2)
		if _, err := io.ReadFull(in, data); err != nil {
			return nil, err
		}
		return string(data[:n]), nil
	case kind == '*':
		list := make([]any, n)
		for i := range list {
			// 列表里有一项是错误，也要把后面的读完，不然下一条命令会读到这一条剩下的
			item, err := readReply(in)
			var said redisError
			if err != nil && !errors.As(err, &said) {
				return nil, err
			}
			list[i] = item
		}
		return list, nil
	}
	return nil, fmt.Errorf("redis: 看不懂的回答 %q", line)
}
