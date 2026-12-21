package mobile

// Plain e-mail over IMAP (read, IDLE push) and SMTP (send), straight from the phone: no server in between.

import (
	"bytes"
	"crypto/rand"
	"crypto/tls"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"html"
	"io"
	"mime"
	"mime/quotedprintable"
	"net"
	"net/smtp"
	"os"
	"path/filepath"
	"regexp"
	"sort"
	"strings"
	"sync"
	"time"

	"github.com/emersion/go-imap"
	"github.com/emersion/go-imap/client"
	_ "github.com/emersion/go-message/charset"
	"github.com/emersion/go-message/mail"
)

type mailCfg struct {
	Email    string `json:"email"`
	Password string `json:"password"`
	IMAP     string `json:"imap"` // host:port, TLS
	SMTP     string `json:"smtp"` // host:port, 465 = TLS, else STARTTLS
	Name     string `json:"name"`
}

type jMail struct {
	UID      uint32 `json:"uid"`
	From     string `json:"from"`
	FromAddr string `json:"fromAddr"`
	To       string `json:"to"`
	Subject  string `json:"subject"`
	Date     string `json:"date"`
	TS       int64  `json:"ts"`
	Seen     bool   `json:"seen"`
	MsgID    string `json:"msgId"`
	Attach   bool   `json:"attach"`
}

var (
	mailMu   sync.Mutex
	mailStop = map[string]chan struct{}{}
)

func mailPath(acc string) string { return filepath.Join(dataDir, "mail_"+safe(acc)+".json") }

func mailLoad(acc string) (*mailCfg, error) {
	b, err := os.ReadFile(mailPath(acc))
	if err != nil {
		return nil, fmt.Errorf("mail account not set up")
	}
	var c mailCfg
	if err := json.Unmarshal(b, &c); err != nil {
		return nil, err
	}
	return &c, nil
}

// MailGuess returns "imapHost:port|smtpHost:port" for an address (known providers, else imap./smtp. of the domain).
func MailGuess(email string) string {
	d := strings.ToLower(email[strings.LastIndex(email, "@")+1:])
	switch d {
	case "gmail.com", "googlemail.com":
		return "imap.gmail.com:993|smtp.gmail.com:465"
	case "outlook.com", "hotmail.com", "live.com", "msn.com", "outlook.com.tr", "hotmail.com.tr":
		return "outlook.office365.com:993|smtp-mail.outlook.com:587"
	case "yahoo.com", "ymail.com", "yahoo.com.tr":
		return "imap.mail.yahoo.com:993|smtp.mail.yahoo.com:465"
	case "icloud.com", "me.com", "mac.com":
		return "imap.mail.me.com:993|smtp.mail.me.com:587"
	case "yandex.com", "yandex.com.tr", "yandex.ru":
		return "imap.yandex.com:993|smtp.yandex.com:465"
	case "gmx.com", "gmx.net", "gmx.de":
		return "imap.gmx.com:993|mail.gmx.com:465"
	case "proton.me", "protonmail.com":
		return "127.0.0.1:1143|127.0.0.1:1025"
	}
	return "imap." + d + ":993|smtp." + d + ":465"
}

func mailDial(c *mailCfg) (*client.Client, error) {
	host := c.IMAP
	if !strings.Contains(host, ":") {
		host += ":993"
	}
	cl, err := client.DialWithDialerTLS(&net.Dialer{Timeout: 20 * time.Second}, host, &tls.Config{ServerName: strings.Split(host, ":")[0]})
	if err != nil {
		return nil, err
	}
	cl.Timeout = 60 * time.Second
	if err := cl.Login(c.Email, c.Password); err != nil {
		cl.Logout()
		return nil, err
	}
	return cl, nil
}

// MailLogin checks the login and saves the account (password stays in the app's private storage).
func MailLogin(acc, email, password, imapHost, smtpHost, name string) error {
	email = strings.TrimSpace(email)
	g := strings.SplitN(MailGuess(email), "|", 2)
	if strings.TrimSpace(imapHost) == "" {
		imapHost = g[0]
	}
	if strings.TrimSpace(smtpHost) == "" {
		smtpHost = g[1]
	}
	c := &mailCfg{Email: email, Password: strings.ReplaceAll(password, " ", ""), IMAP: strings.TrimSpace(imapHost), SMTP: strings.TrimSpace(smtpHost), Name: name}
	cl, err := mailDial(c)
	if err != nil {
		return fmt.Errorf("login failed: %v", err)
	}
	cl.Logout()
	b, _ := json.Marshal(c)
	if err := os.WriteFile(mailPath(acc), b, 0o600); err != nil {
		return err
	}
	MailConnect(acc)
	return nil
}

// MailLogout forgets the account.
func MailLogout(acc string) {
	MailStop(acc)
	_ = os.Remove(mailPath(acc))
}

// MailStop ends the push (IDLE) connection.
func MailStop(acc string) {
	mailMu.Lock()
	if ch, ok := mailStop[acc]; ok {
		close(ch)
		delete(mailStop, acc)
	}
	mailMu.Unlock()
}

// MailConnect loads the newest mails and keeps an IDLE connection open for new ones.
func MailConnect(acc string) {
	c, err := mailLoad(acc)
	if err != nil {
		return
	}
	mailMu.Lock()
	if _, ok := mailStop[acc]; ok {
		mailMu.Unlock()
		go func() { _ = mailList(acc, c, 0, 60) }()
		return
	}
	stop := make(chan struct{})
	mailStop[acc] = stop
	mailMu.Unlock()
	go mailLoop(acc, c, stop)
}

func mailLoop(acc string, c *mailCfg, stop chan struct{}) {
	backoff := 5 * time.Second
	var last uint32
	first := true
	for {
		select {
		case <-stop:
			return
		default:
		}
		err := func() error {
			cl, err := mailDial(c)
			if err != nil {
				return err
			}
			defer cl.Logout()
			st, err := cl.Select("INBOX", false)
			if err != nil {
				return err
			}
			emit("mail_state", acc, map[string]any{"ok": true, "email": c.Email})
			backoff = 5 * time.Second
			next := st.UidNext
			if first {
				first = false
				_ = mailList(acc, c, 0, 60)
			} else if last > 0 && next > last {
				mailNew(acc, cl, last, next)
			}
			last = next
			for {
				updates := make(chan client.Update, 16)
				cl.Updates = updates
				idleStop := make(chan struct{})
				done := make(chan error, 1)
				go func() { done <- cl.Idle(idleStop, &client.IdleOptions{LogoutTimeout: 20 * time.Minute}) }()
				changed := false
			wait:
				for {
					select {
					case <-stop:
						close(idleStop)
						<-done
						return nil
					case u := <-updates:
						if _, ok := u.(*client.MailboxUpdate); ok {
							changed = true
							close(idleStop)
							<-done
							break wait
						}
					case err := <-done:
						cl.Updates = nil
						return err
					}
				}
				cl.Updates = nil
				if changed {
					st, err := cl.Select("INBOX", false)
					if err != nil {
						return err
					}
					if st.UidNext > last {
						mailNew(acc, cl, last, st.UidNext)
						last = st.UidNext
					}
				}
			}
		}()
		select {
		case <-stop:
			return
		default:
		}
		if err != nil {
			emit("mail_state", acc, map[string]any{"ok": false, "error": err.Error()})
		}
		time.Sleep(backoff)
		if backoff < 5*time.Minute {
			backoff *= 2
		}
	}
}

var mailItems = []imap.FetchItem{imap.FetchEnvelope, imap.FetchFlags, imap.FetchUid, imap.FetchBodyStructure}

func toJMail(m *imap.Message) jMail {
	j := jMail{UID: m.Uid}
	if e := m.Envelope; e != nil {
		j.Subject = e.Subject
		j.MsgID = e.MessageId
		if !e.Date.IsZero() {
			j.TS = e.Date.UnixMilli()
			j.Date = e.Date.Local().Format("2006-01-02 15:04")
		}
		if len(e.From) > 0 {
			j.From = e.From[0].PersonalName
			j.FromAddr = e.From[0].Address()
			if j.From == "" {
				j.From = j.FromAddr
			}
		}
		var to []string
		for _, a := range e.To {
			to = append(to, a.Address())
		}
		j.To = strings.Join(to, ", ")
	}
	for _, f := range m.Flags {
		if f == imap.SeenFlag {
			j.Seen = true
		}
	}
	if bs := m.BodyStructure; bs != nil {
		bs.Walk(func(path []int, part *imap.BodyStructure) bool {
			if strings.EqualFold(part.Disposition, "attachment") {
				j.Attach = true
			}
			return true
		})
	}
	return j
}

func mailNew(acc string, cl *client.Client, from, to uint32) {
	set := new(imap.SeqSet)
	set.AddRange(from, to)
	ch := make(chan *imap.Message, 20)
	go func() { _ = cl.UidFetch(set, mailItems, ch) }()
	for m := range ch {
		if m.Uid >= from {
			emit("mail_new", acc, map[string]any{"mail": toJMail(m)})
		}
	}
}

// mailList emits a page of the inbox, newest first. before=0: the newest; else mails with UID < before.
func mailList(acc string, c *mailCfg, before uint32, n int) error {
	cl, err := mailDial(c)
	if err != nil {
		emit("mail_state", acc, map[string]any{"ok": false, "error": err.Error()})
		return err
	}
	defer cl.Logout()
	st, err := cl.Select("INBOX", true)
	if err != nil {
		return err
	}
	if st.Messages == 0 {
		emit("mail_list", acc, map[string]any{"mails": []jMail{}, "older": before > 0})
		return nil
	}
	set := new(imap.SeqSet)
	if before == 0 {
		lo := uint32(1)
		if st.Messages > uint32(n) {
			lo = st.Messages - uint32(n) + 1
		}
		set.AddRange(lo, st.Messages)
		ch := make(chan *imap.Message, n)
		go func() { _ = cl.Fetch(set, mailItems, ch) }()
		return mailEmitList(acc, ch, false)
	}
	uids, err := cl.UidSearch(&imap.SearchCriteria{Uid: func() *imap.SeqSet { s := new(imap.SeqSet); s.AddRange(1, before-1); return s }()})
	if err != nil || len(uids) == 0 {
		emit("mail_list", acc, map[string]any{"mails": []jMail{}, "older": true})
		return err
	}
	sort.Slice(uids, func(i, j int) bool { return uids[i] < uids[j] })
	if len(uids) > n {
		uids = uids[len(uids)-n:]
	}
	us := new(imap.SeqSet)
	us.AddNum(uids...)
	ch := make(chan *imap.Message, n)
	go func() { _ = cl.UidFetch(us, mailItems, ch) }()
	return mailEmitList(acc, ch, true)
}

func mailEmitList(acc string, ch chan *imap.Message, older bool) error {
	var out []jMail
	for m := range ch {
		out = append(out, toJMail(m))
	}
	sort.Slice(out, func(i, j int) bool { return out[i].UID > out[j].UID })
	emit("mail_list", acc, map[string]any{"mails": out, "older": older})
	return nil
}

// MailRefresh reloads the newest page; MailOlder loads the page before a UID.
func MailRefresh(acc string) {
	if c, err := mailLoad(acc); err == nil {
		go func() { _ = mailList(acc, c, 0, 60) }()
	}
}

func MailOlder(acc string, before int64) {
	if c, err := mailLoad(acc); err == nil && before > 1 {
		go func() { _ = mailList(acc, c, uint32(before), 40) }()
	}
}

var tagRe = regexp.MustCompile(`(?s)<(script|style)[^>]*>.*?</(script|style)>|<[^>]+>`)

// MailBody returns {"text","html","attachments":[{"name","path"}]} and marks the mail read.
func MailBody(acc string, uid int64) (string, error) {
	c, err := mailLoad(acc)
	if err != nil {
		return "", err
	}
	cl, err := mailDial(c)
	if err != nil {
		return "", err
	}
	defer cl.Logout()
	if _, err := cl.Select("INBOX", false); err != nil {
		return "", err
	}
	set := new(imap.SeqSet)
	set.AddNum(uint32(uid))
	sec := &imap.BodySectionName{}
	ch := make(chan *imap.Message, 1)
	go func() { _ = cl.UidFetch(set, []imap.FetchItem{sec.FetchItem()}, ch) }()
	m := <-ch
	for range ch {
	}
	if m == nil {
		return "", fmt.Errorf("mail not found")
	}
	r := m.GetBody(sec)
	if r == nil {
		return "", fmt.Errorf("empty mail")
	}
	mr, err := mail.CreateReader(r)
	if err != nil {
		return "", err
	}
	var text, htm string
	var atts []map[string]string
	for {
		p, err := mr.NextPart()
		if err == io.EOF {
			break
		}
		if err != nil {
			break
		}
		switch h := p.Header.(type) {
		case *mail.InlineHeader:
			ct, _, _ := h.ContentType()
			b, _ := io.ReadAll(io.LimitReader(p.Body, 4<<20))
			if strings.HasPrefix(ct, "text/html") && htm == "" {
				htm = string(b)
			} else if strings.HasPrefix(ct, "text/plain") && text == "" {
				text = string(b)
			}
		case *mail.AttachmentHeader:
			name, _ := h.Filename()
			if name == "" {
				name = "attachment"
			}
			dst := mediaPath("mail_" + safe(acc) + "_" + fmt.Sprint(uid) + "_" + safe(name))
			if f, err := os.Create(dst); err == nil {
				_, _ = io.Copy(f, io.LimitReader(p.Body, 50<<20))
				f.Close()
				atts = append(atts, map[string]string{"name": name, "path": filepath.Base(dst)})
			}
		}
	}
	if text == "" && htm != "" {
		t := tagRe.ReplaceAllString(strings.NewReplacer("<br>", "\n", "<br/>", "\n", "<br />", "\n", "</p>", "\n\n", "</div>", "\n").Replace(htm), "")
		text = strings.TrimSpace(html.UnescapeString(t))
	}
	_ = cl.UidStore(set, imap.FormatFlagsOp(imap.AddFlags, true), []interface{}{imap.SeenFlag}, nil)
	b, _ := json.Marshal(map[string]any{"text": text, "html": htm, "attachments": atts})
	return string(b), nil
}

// MailDelete moves a mail to the trash (flags \Deleted and expunges).
func MailDelete(acc string, uid int64) error {
	c, err := mailLoad(acc)
	if err != nil {
		return err
	}
	cl, err := mailDial(c)
	if err != nil {
		return err
	}
	defer cl.Logout()
	if _, err := cl.Select("INBOX", false); err != nil {
		return err
	}
	set := new(imap.SeqSet)
	set.AddNum(uint32(uid))
	if err := cl.UidStore(set, imap.FormatFlagsOp(imap.AddFlags, true), []interface{}{imap.DeletedFlag}, nil); err != nil {
		return err
	}
	return cl.Expunge(nil)
}

func qp(s string) string {
	var b bytes.Buffer
	w := quotedprintable.NewWriter(&b)
	_, _ = w.Write([]byte(s))
	w.Close()
	return b.String()
}

// MailSend sends a plain-text mail. to: comma separated; inReplyTo: Message-ID of the mail answered ("" for new).
func MailSend(acc, to, subject, body, inReplyTo string) error {
	c, err := mailLoad(acc)
	if err != nil {
		return err
	}
	var rcpt []string
	for _, a := range strings.Split(to, ",") {
		if a = strings.TrimSpace(a); a != "" {
			if i := strings.LastIndex(a, "<"); i >= 0 {
				a = strings.Trim(a[i:], "<> ")
			}
			rcpt = append(rcpt, a)
		}
	}
	if len(rcpt) == 0 {
		return fmt.Errorf("no recipient")
	}
	rb := make([]byte, 12)
	_, _ = rand.Read(rb)
	domain := c.Email[strings.LastIndex(c.Email, "@")+1:]
	from := c.Email
	if c.Name != "" {
		from = mime.QEncoding.Encode("utf-8", c.Name) + " <" + c.Email + ">"
	}
	var m strings.Builder
	m.WriteString("From: " + from + "\r\n")
	m.WriteString("To: " + strings.Join(rcpt, ", ") + "\r\n")
	m.WriteString("Subject: " + mime.QEncoding.Encode("utf-8", subject) + "\r\n")
	m.WriteString("Date: " + time.Now().Format(time.RFC1123Z) + "\r\n")
	m.WriteString("Message-ID: <" + hex.EncodeToString(rb) + "@" + domain + ">\r\n")
	if inReplyTo != "" {
		m.WriteString("In-Reply-To: " + inReplyTo + "\r\nReferences: " + inReplyTo + "\r\n")
	}
	m.WriteString("MIME-Version: 1.0\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Transfer-Encoding: quoted-printable\r\n\r\n")
	m.WriteString(qp(strings.ReplaceAll(body, "\n", "\r\n")))
	host := c.SMTP
	if !strings.Contains(host, ":") {
		host += ":465"
	}
	hn := strings.Split(host, ":")[0]
	auth := smtp.PlainAuth("", c.Email, c.Password, hn)
	var sc *smtp.Client
	if strings.HasSuffix(host, ":465") {
		conn, err := tls.DialWithDialer(&net.Dialer{Timeout: 20 * time.Second}, "tcp", host, &tls.Config{ServerName: hn})
		if err != nil {
			return err
		}
		if sc, err = smtp.NewClient(conn, hn); err != nil {
			return err
		}
	} else {
		conn, err := net.DialTimeout("tcp", host, 20*time.Second)
		if err != nil {
			return err
		}
		if sc, err = smtp.NewClient(conn, hn); err != nil {
			return err
		}
		if err := sc.StartTLS(&tls.Config{ServerName: hn}); err != nil {
			return err
		}
	}
	defer sc.Close()
	if err := sc.Auth(auth); err != nil {
		return err
	}
	if err := sc.Mail(c.Email); err != nil {
		return err
	}
	for _, r := range rcpt {
		if err := sc.Rcpt(r); err != nil {
			return err
		}
	}
	w, err := sc.Data()
	if err != nil {
		return err
	}
	if _, err := w.Write([]byte(m.String())); err != nil {
		return err
	}
	if err := w.Close(); err != nil {
		return err
	}
	return sc.Quit()
}
