# Zipper To Wonderland

Build a mobile-first web app called "Zipper Lock Screen" that replicates the video.

The lock screen is a giant realistic vertical metal zipper in the middle of the screen. The screen is split in two and zipped closed. The user must grab the zipper puller ring and drag down to unzip and unlock.

Visuals:
- Fullscreen wallpaper behind the zipper. Include 3 wallpapers: Jujutsu Kaisen blue and red style, fire with blue zipper border and red moon, and custom image upload from device/gallery.
- Realistic 3D zipper with metallic shiny teeth on left and right, and gold slider with round ring puller in center.
- When closed, wallpaper is hidden behind fabric texture.
- When dragging down, teeth separate left and right, wallpaper reveals from top to bottom.
- Play realistic zip sound (Web Audio) and vibration haptics while dragging.
- Show time, date, and search bar at top when partially opened.
- If dragged more than 80% to bottom, auto animate to fully open and unlock to a simulated home screen.
- If released before 80%, spring back up and zip closed with bounce animation.

Technical:
- Use Canvas for 60fps realistic metallic zipper teeth and puller.
- Touch/mouse draggable puller that tracks the pointer smoothly.
- Spring physics for snap back.
- PWA and fullscreen mobile optimization.

This project was built with [Lovable](https://lovable.dev).

**Live app**: https://zipper-to-wonderland.lovable.app

## Build with Lovable

Continue developing this project in the [Lovable editor](https://lovable.dev/projects/656afb43-e44b-4604-ab8c-b6fa66243805).

- **Ship faster**: describe what you want to build and Lovable handles the code.
- **Stay in sync**: every change made in Lovable is committed straight to this repository.
- **Full ownership**: this code is yours. Push to `main` on GitHub and your changes sync back into Lovable, ready for your next prompt.

## Development

Prefer working locally? You need Node.js and npm — [install with nvm](https://github.com/nvm-sh/nvm#installing-and-updating).

```sh
git clone <this-repository-url>
cd <repository-name>
npm i
npm run dev
```
