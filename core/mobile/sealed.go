package mobile

// Files of the core (sessions, votes) are kept encrypted. The app hands over the key at start; it is itself
// locked with a key that never leaves the phone's secure hardware. Files from before are read as they are
// and encrypted when they are written next.

import (
	"bytes"
	"context"
	"crypto/aes"
	"crypto/cipher"
	"crypto/rand"
	"errors"
	"os"

	"github.com/gotd/td/session"
)

var sealMark = []byte("BPS1")

var sealer cipher.AEAD

// SetKey gives the core the 32-byte key for its files. Call it before anything else.
func SetKey(key []byte) error {
	b, err := aes.NewCipher(append([]byte(nil), key...))
	if err != nil {
		return err
	}
	sealer, err = cipher.NewGCM(b)
	return err
}

// The app writes the same form: mark, 12 bytes nonce, AES-GCM of the content with the mark as extra data.
func seal(b []byte) ([]byte, error) {
	if sealer == nil {
		return b, nil
	}
	n := make([]byte, 12)
	if _, err := rand.Read(n); err != nil {
		return nil, err
	}
	return sealer.Seal(append(append([]byte(nil), sealMark...), n...), n, b, sealMark), nil
}

func unseal(b []byte) ([]byte, error) {
	if !bytes.HasPrefix(b, sealMark) {
		return b, nil
	}
	if sealer == nil || len(b) < 16 {
		return nil, errors.New("locked file")
	}
	return sealer.Open(nil, b[4:16], b[16:], sealMark)
}

func readSealed(path string) ([]byte, error) {
	b, err := os.ReadFile(path)
	if err != nil {
		return nil, err
	}
	return unseal(b)
}

func writeSealed(path string, b []byte) error {
	// a file that cannot be opened right now is never written over
	if old, err := os.ReadFile(path); err == nil && sealer == nil && bytes.HasPrefix(old, sealMark) {
		return errors.New("locked file")
	}
	s, err := seal(b)
	if err != nil {
		return err
	}
	tmp := path + ".tmp"
	if err = os.WriteFile(tmp, s, 0o600); err != nil {
		return err
	}
	return os.Rename(tmp, path)
}

// sealedSession keeps the Telegram session.
type sealedSession string

func (p sealedSession) LoadSession(context.Context) ([]byte, error) {
	b, err := readSealed(string(p))
	if errors.Is(err, os.ErrNotExist) {
		return nil, session.ErrNotFound
	}
	return b, err
}

func (p sealedSession) StoreSession(_ context.Context, b []byte) error {
	return writeSealed(string(p), b)
}
