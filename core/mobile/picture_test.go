package mobile

import (
	"bytes"
	"image"
	"image/color"
	"image/jpeg"
	"testing"
)

func TestPictureOf(t *testing.T) {
	p := image.NewRGBA(image.Rect(0, 0, 900, 1600))
	for y := 0; y < 800; y++ {
		for x := 0; x < 900; x++ {
			p.SetRGBA(x, y, color.RGBA{255, 0, 0, 255})
		}
	}
	var b bytes.Buffer
	if err := jpeg.Encode(&b, p, nil); err != nil {
		t.Fatal(err)
	}
	w, h, small := pictureOf("image", b.Bytes())
	s, err := jpeg.Decode(bytes.NewReader(small))
	if w != 900 || h != 1600 || err != nil || s.Bounds().Dx() != 54 || s.Bounds().Dy() != 96 {
		t.Fatal(w, h, err)
	}
	if r, _, _, _ := s.At(27, 10).RGBA(); r>>8 < 200 {
		t.Fatal("top is not red", r>>8)
	}
	if w, _, small := pictureOf("image", []byte("no picture")); w != 0 || small != nil {
		t.Fatal("read what is no picture")
	}
}
