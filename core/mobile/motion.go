package mobile

import (
	"context"
	"time"

	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/proto/waE2E"
	"go.mau.fi/whatsmeow/types"
	"google.golang.org/protobuf/proto"
)

// motionStart is where the video inside a motion photo (a JPEG with an MP4 behind it) begins, or 0.
func motionStart(data []byte) int {
	if len(data) < 64 || data[0] != 0xFF || data[1] != 0xD8 {
		return 0
	}
	for i := 8; i+12 <= len(data); i++ {
		if data[i] != 'f' || string(data[i:i+4]) != "ftyp" {
			continue
		}
		size := int(data[i-4])<<24 | int(data[i-3])<<16 | int(data[i-2])<<8 | int(data[i-1])
		switch string(data[i+4 : i+8]) {
		case "isom", "iso2", "mp41", "mp42", "avc1", "qt  ":
			if size >= 16 && size <= 64 {
				return i - 4
			}
		}
	}
	return 0
}

// sendMotion sends the moving part of the motion photo that went out as message parent.
func (a *waAccount) sendMotion(ctx context.Context, jid types.JID, parent types.MessageID, clip []byte) error {
	up, err := a.client.Upload(ctx, clip, whatsmeow.MediaVideo)
	if err != nil {
		return err
	}
	own := jid
	if a.client.Store.ID != nil {
		own = a.client.Store.ID.ToNonAD()
	}
	video := &waE2E.VideoMessage{Mimetype: proto.String("video/mp4"), URL: &up.URL, DirectPath: &up.DirectPath, MediaKey: up.MediaKey,
		FileEncSHA256: up.FileEncSHA256, FileSHA256: up.FileSHA256, FileLength: proto.Uint64(uint64(len(clip))), MediaKeyTimestamp: proto.Int64(time.Now().Unix()),
		ContextInfo: &waE2E.ContextInfo{PairedMediaType: waE2E.ContextInfo_MOTION_PHOTO_CHILD.Enum()}}
	_, err = a.client.SendMessage(ctx, jid, &waE2E.Message{
		AssociatedChildMessage: &waE2E.FutureProofMessage{Message: &waE2E.Message{VideoMessage: video}},
		MessageContextInfo: &waE2E.MessageContextInfo{MessageAssociation: &waE2E.MessageAssociation{
			AssociationType: waE2E.MessageAssociation_MOTION_PHOTO.Enum(), ParentMessageKey: a.client.BuildMessageKey(jid, own, parent)}},
	})
	return err
}
