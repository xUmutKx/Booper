package mobile

import (
	"context"
	"encoding/json"
	"fmt"
	"os"
	"slices"
	"sort"
	"strconv"
	"strings"
	"time"

	"github.com/gotd/td/telegram/downloader"
	"github.com/gotd/td/tg"
	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/types"
)

// ---- one person (or group) from close by: the large picture, the number and what they say about themselves ----

type jPerson struct {
	ID    string `json:"id"`
	Phone string `json:"phone"`
	About string `json:"about"`
	Pic   string `json:"pic"` // web address or "bm:" file of the large picture
}

// PersonCard looks somebody up: by id, or by the message they wrote in chat, or by the name they carry there.
func PersonCard(acc, network, chat, msgID, id, name string) (string, error) {
	var p jPerson
	var err error
	switch network {
	case "whatsapp":
		p, err = waEnsure(acc).person(chat, msgID, id, name)
	case "telegram":
		p, err = tgEnsure(acc).person(id, name)
	default:
		return "", fmt.Errorf("not supported on this network")
	}
	if err != nil {
		return "", err
	}
	b, err := json.Marshal(p)
	return string(b), err
}

// sameName compares names the way they are shown: without the ~ of unsaved people, numbers by their digits.
func sameName(a, b string) bool {
	clean := func(s string) string { return strings.ToLower(strings.TrimSpace(strings.TrimLeft(s, "~ "))) }
	x, y := clean(a), clean(b)
	if x == "" || y == "" {
		return false
	}
	if x == y {
		return true
	}
	num := func(s string) string {
		if strings.ContainsFunc(s, func(r rune) bool { return !strings.ContainsRune("0123456789+ ()-", r) }) {
			return ""
		}
		return strings.NewReplacer("+", "", " ", "", "(", "", ")", "", "-", "").Replace(s)
	}
	return num(x) != "" && num(x) == num(y)
}

func (a *waAccount) person(chat, msgID, id, name string) (jPerson, error) {
	if err := a.init(); err != nil {
		return jPerson{}, err
	}
	ctx, stop := context.WithTimeout(context.Background(), 30*time.Second)
	defer stop()
	var j types.JID
	if id != "" {
		x, err := parseJID(id)
		if err != nil {
			return jPerson{}, err
		}
		j = x
	} else if msgID != "" {
		j, _ = a.senderOf(msgID)
	}
	j = j.ToNonAD()
	// the member list gives the ids of everybody and, where the group shows them, the numbers
	if g, err := parseJID(chat); err == nil && g.Server == types.GroupServer && (j.IsEmpty() || a.canon(j, types.EmptyJID).Server == types.HiddenUserServer) {
		if gi, err := a.client.GetGroupInfo(ctx, g); err == nil {
			a.learnParticipants(gi)
			if j.IsEmpty() {
				var hits []types.JID
				for _, p := range gi.Participants {
					if sameName(a.senderName(p.JID, p.PhoneNumber, ""), name) {
						hits = append(hits, p.JID)
					}
				}
				// two people of one name: nobody is better than the wrong one
				if len(hits) == 1 {
					j = hits[0].ToNonAD()
				}
			}
		}
	}
	if j.IsEmpty() {
		return jPerson{}, fmt.Errorf("person not found")
	}
	to := a.canon(j, types.EmptyJID)
	p := jPerson{ID: to.String()}
	if to.Server == types.DefaultUserServer {
		p.Phone = to.User
	}
	also := types.EmptyJID
	if msgID != "" {
		also, _ = a.senderOf(msgID)
	}
	p.Pic = a.largePic(ctx, to, j, also.ToNonAD())
	if to.Server == types.DefaultUserServer || to.Server == types.HiddenUserServer {
		if m, err := a.client.GetUserInfo(ctx, []types.JID{to}); err == nil {
			for _, u := range m {
				p.About = u.Status
			}
		}
	}
	return p, nil
}

func (a *tgAccount) person(id, name string) (jPerson, error) {
	if err := a.waitReady(); err != nil {
		return jPerson{}, err
	}
	if id == "" {
		a.mu.Lock()
		for k, u := range a.users {
			if sameName(u.FirstName+" "+u.LastName, name) {
				if id != "" { // two people of one name
					id = ""
					break
				}
				id = "u" + strconv.FormatInt(k, 10)
			}
		}
		a.mu.Unlock()
	}
	peer, err := a.inputPeer(id)
	if err != nil {
		return jPerson{}, err
	}
	p := jPerson{ID: id}
	n, _ := strconv.ParseInt(id[1:], 10, 64)
	var pid int64
	a.mu.Lock()
	switch id[0] {
	case 'u':
		if u, ok := a.users[n]; ok {
			p.Phone = u.Phone
			if x, ok := u.Photo.(*tg.UserProfilePhoto); ok {
				pid = x.PhotoID
			}
		}
	case 'c':
		if c, ok := a.chats[n]; ok {
			if x, ok := c.Photo.(*tg.ChatPhoto); ok {
				pid = x.PhotoID
			}
		}
	case 'h':
		if c, ok := a.channels[n]; ok {
			if x, ok := c.Photo.(*tg.ChatPhoto); ok {
				pid = x.PhotoID
			}
		}
	}
	a.mu.Unlock()
	if pid != 0 {
		fname := "tg_avb_" + safe(a.id) + "_" + id + "_" + strconv.FormatInt(pid, 10) + ".jpg"
		f := mediaPath(fname)
		_, err := os.Stat(f)
		if err != nil {
			if _, err = downloader.NewDownloader().Download(a.api, &tg.InputPeerPhotoFileLocation{Big: true, Peer: peer, PhotoID: pid}).ToPath(a.ctx, f+".part"); err == nil {
				err = os.Rename(f+".part", f)
			}
		}
		if err == nil {
			p.Pic = "bm:" + fname
		}
	}
	if u, ok := peer.(*tg.InputPeerUser); ok {
		if full, err := a.api.UsersGetFullUser(a.ctx, &tg.InputUser{UserID: u.UserID, AccessHash: u.AccessHash}); err == nil {
			p.About = full.FullUser.About
		}
	}
	return p, nil
}

// ---- who voted for what ----

type jVoter struct {
	ID    string `json:"id"`
	Name  string `json:"name"`
	Me    bool   `json:"me"`
	Picks []int  `json:"picks"`
}

// PollVoters tells who chose what in a poll: {"hidden":true} when the poll keeps that secret, else {"people":[...]}.
func PollVoters(acc, network, chat, msgID string) (string, error) {
	var l []jVoter
	var err error
	hidden := false
	switch network {
	case "whatsapp":
		l, err = waEnsure(acc).pollVoters(msgID)
	case "telegram":
		l, hidden, err = tgEnsure(acc).pollVoters(chat, msgID)
	default:
		return "", fmt.Errorf("polls are not supported on this network")
	}
	if err != nil {
		return "", err
	}
	sort.SliceStable(l, func(i, j int) bool {
		if l[i].Me != l[j].Me {
			return l[i].Me
		}
		return l[i].Name < l[j].Name
	})
	b, err := json.Marshal(map[string]any{"hidden": hidden, "people": l})
	return string(b), err
}

func (a *waAccount) pollVoters(msgID string) ([]jVoter, error) {
	if err := a.init(); err != nil {
		return nil, err
	}
	out := []jVoter{}
	a.mu.Lock()
	if p := a.pollsLocked()[msgID]; p != nil {
		for who, v := range p.Votes {
			out = append(out, jVoter{ID: who, Me: who == "me", Picks: append([]int{}, v...)})
		}
	}
	a.mu.Unlock()
	for i := range out {
		if out[i].Me {
			out[i].ID = ""
			continue
		}
		if j, err := types.ParseJID(out[i].ID); err == nil {
			out[i].Name = a.senderName(j, types.EmptyJID, "")
			a.senderAvatarLater(j, out[i].Name)
		}
	}
	return out, nil
}

func (a *tgAccount) pollVoters(chat, msgID string) ([]jVoter, bool, error) {
	if err := a.waitReady(); err != nil {
		return nil, false, err
	}
	id, err := strconv.Atoi(msgID)
	if err != nil {
		return nil, false, err
	}
	p := a.findPoll(chat, id)
	if p == nil {
		return nil, false, nil // not read since the app started
	}
	a.mu.Lock()
	_, keys := p.options()
	public, voted := p.poll.PublicVoters, len(p.chosen) > 0 || p.poll.Closed
	a.mu.Unlock()
	if !public {
		return nil, true, nil
	}
	if !voted { // Telegram shows the others only to those who voted
		return nil, false, nil
	}
	peer, err := a.inputPeer(chat)
	if err != nil {
		return nil, false, err
	}
	number := map[string]int{}
	for i, k := range keys {
		number[string(k)] = i
	}
	out := []jVoter{}
	var faces []string
	add := func(who tg.PeerClass, opts ...[]byte) {
		k := peerKey(who)
		if len(k) < 2 {
			return
		}
		v := jVoter{ID: k, Me: k == "u"+strconv.FormatInt(a.selfID, 10)}
		v.Name, _ = a.peerTitle(k)
		for _, o := range opts {
			if i, ok := number[string(o)]; ok {
				v.Picks = append(v.Picks, i)
			}
		}
		out = append(out, v)
		faces = append(faces, k)
	}
	offset := ""
	for page := 0; page < 6; page++ {
		req := &tg.MessagesGetPollVotesRequest{Peer: peer, ID: id, Limit: 50}
		if offset != "" {
			req.SetOffset(offset)
		}
		r, err := a.api.MessagesGetPollVotes(a.ctx, req)
		if err != nil {
			return nil, false, err
		}
		a.absorbLists(r.Users, r.Chats)
		for _, v := range r.Votes {
			switch x := v.(type) {
			case *tg.MessagePeerVote:
				add(x.Peer, x.Option)
			case *tg.MessagePeerVoteMultiple:
				add(x.Peer, x.Options...)
			}
		}
		if offset = r.NextOffset; offset == "" {
			break
		}
	}
	go a.avatars(faces)
	return out, false, nil
}

// MemberPic is the address of one group member's picture in full size; empty when there is none or it is hidden.
func MemberPic(acc, network, id string) string {
	if network != "whatsapp" {
		return ""
	}
	a := waEnsure(acc)
	if a.init() != nil {
		return ""
	}
	j, err := parseJID(id)
	if err != nil {
		return ""
	}
	j = j.ToNonAD()
	ctx, stop := context.WithTimeout(context.Background(), 15*time.Second)
	defer stop()
	return a.largePic(ctx, a.canon(j, types.EmptyJID), j)
}

// largePic is the address of somebody's picture. WhatsApp knows a person by number and by a hidden id and may give the
// picture of a group member under only one of them, so each is asked; the small one is better than none.
func (a *waAccount) largePic(ctx context.Context, ids ...types.JID) string {
	var all []types.JID
	add := func(j types.JID) {
		if !j.IsEmpty() && !slices.Contains(all, j) {
			all = append(all, j)
		}
	}
	for _, j := range ids {
		add(j)
	}
	for _, j := range ids {
		if j.Server == types.DefaultUserServer && a.client.Store.LIDs != nil {
			if l, err := a.client.Store.LIDs.GetLIDForPN(ctx, j); err == nil {
				add(l.ToNonAD())
			}
		}
	}
	for _, small := range []bool{false, true} {
		for _, j := range all {
			if info, err := a.client.GetProfilePictureInfo(ctx, j, &whatsmeow.GetProfilePictureParams{Preview: small}); err == nil && info != nil && info.URL != "" {
				return info.URL
			}
		}
	}
	return ""
}
