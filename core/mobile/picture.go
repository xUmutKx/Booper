package mobile

import (
	"bytes"
	"image"
	"image/color"
	"image/jpeg"
)

// liveMark stands in the place of a duration on the picture of a live photo.
const liveMark = "live"

// pictureOf is the size of a picture that is sent and a small copy of it: with them the other side shows it in its real
// shape before it is loaded. All zero when it can not be read.
func pictureOf(kind string, data []byte) (int, int, []byte) {
	if kind != "image" {
		return 0, 0, nil
	}
	c, _, err := image.DecodeConfig(bytes.NewReader(data))
	if err != nil {
		return 0, 0, nil
	}
	if c.Width*c.Height > 24_000_000 {
		return c.Width, c.Height, nil // too much memory for a small copy
	}
	p, _, err := image.Decode(bytes.NewReader(data))
	if err != nil {
		return c.Width, c.Height, nil
	}
	return c.Width, c.Height, smallOf(p, 96)
}

// smallOf is p as a JPEG whose longer side is max.
func smallOf(p image.Image, max int) []byte {
	b := p.Bounds()
	w, h := b.Dx(), b.Dy()
	if w < 1 || h < 1 {
		return nil
	}
	tw, th := w, h
	if long := max; w >= h && w > long {
		tw, th = long, h*long/w
	} else if h > w && h > long {
		tw, th = w*long/h, long
	}
	if tw < 1 {
		tw = 1
	}
	if th < 1 {
		th = 1
	}
	out := image.NewRGBA(image.Rect(0, 0, tw, th))
	const n = 4 // points looked at per side of a square
	for y := 0; y < th; y++ {
		for x := 0; x < tw; x++ {
			var r, g, bl uint32
			for j := 0; j < n; j++ {
				for i := 0; i < n; i++ {
					cr, cg, cb, _ := p.At(b.Min.X+(x*n+i)*w/(tw*n), b.Min.Y+(y*n+j)*h/(th*n)).RGBA()
					r, g, bl = r+cr>>8, g+cg>>8, bl+cb>>8
				}
			}
			out.SetRGBA(x, y, color.RGBA{uint8(r / (n * n)), uint8(g / (n * n)), uint8(bl / (n * n)), 255})
		}
	}
	var buf bytes.Buffer
	if jpeg.Encode(&buf, out, &jpeg.Options{Quality: 60}) != nil {
		return nil
	}
	return buf.Bytes()
}
