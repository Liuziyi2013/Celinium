'use strict';
const shapes={
 book:'M5 3h14v18H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2Zm-2 16q0-2 2-2h14M9 3v8l3-2 3 2V3',
 menu:'M3 6h18M3 12h18M3 18h18',pause:'M9 5v14M15 5v14',play:'M7 4.5v15l12-7.5z',
 moon:'M20.7 14.3A9 9 0 0 1 9.8 3.3a9 9 0 1 0 10.9 11Z',
 sun:'M16.5 12a4.5 4.5 0 1 1-9 0 4.5 4.5 0 0 1 9 0ZM12 2v2M12 20v2M2 12h2M20 12h2M5 5l1.4 1.4M17.6 17.6 19 19M5 19l1.4-1.4M17.6 6.4 19 5',
 auto:'M3 4.5h18v13H3zM9 21h6M12 18v3',
 cards:'M3 6h13q2 0 2 2v10q0 2-2 2H5q-2 0-2-2V6ZM6 3h13q2 0 2 2v12M7 10h7M7 14h4',
 info:'M21 12a9 9 0 1 1-18 0 9 9 0 1 1 18 0ZM12 11v5M12 8v.1',
 grid:'M3 3h7v7H3zM14 3h7v7h-7zM3 14h7v7H3zM14 14h7v7h-7z',
 calendar:'M3 7q0-2 2-2h14q2 0 2 2v12q0 2-2 2H5q-2 0-2-2ZM3 10h18M7 3v4M17 3v4M7 14h2M12 14h2M7 17h2',
 hide:'M3 3l18 18M9.9 5.3A12 12 0 0 1 22 12a16 16 0 0 1-3.1 4.2M6 6.8A13 13 0 0 0 2 12q5 10 15.1 5.9M10 10a3 3 0 0 0 4 4',
 palette:'M12 3a9 9 0 0 0 0 18q2 0 2-2l-.7-2q-.3-2 2.2-2H17a4 4 0 0 0 4-4c0-4-4-8-9-8ZM7 12v.1M9 8v.1M14 7v.1M17 10v.1',
 home:'M3 10 12 3l9 7v10h-6v-6H9v6H3z',library:'M3 5v15M7 4v16M11 4h4v16h-4zM18 5l4 14',stats:'M4 20v-7h3v7zM11 20V4h3v16zM18 20V9h3v11z',settings:'M4 7h5m4 0h7M4 17h10m4 0h2 M13 7a2 2 0 1 1-4 0 2 2 0 1 1 4 0ZM18 17a2 2 0 1 1-4 0 2 2 0 1 1 4 0Z',
 plus:'M5 12h14M12 5v14',close:'m6 6 12 12M6 18 18 6',photo:'M5 3h14q2 0 2 2v14q0 2-2 2H5q-2 0-2-2V5q0-2 2-2ZM3 17l5-5 4 4 3-4 6 6M16 8a1 1 0 1 1-2 0 1 1 0 1 1 2 0Z',paste:'M9 5H5v16h14V5h-4M9 3h6v4H9zM9 12h6m-6 4h4',folder:'M2 5h8l2 2h10v12H2zM2 10h20',inbox:'M3 13h5l2 4h4l2-4h5M5 4h14l2 9v7H3v-7Z',
 right:'m9 6 6 6-6 6',left:'m15 6-6 6 6 6',forward:'M4 12h16m-7-7 7 7-7 7',check:'m4 12 5 5L20 6',undo:'M9 5 3 11l6 6M3 11h11q7 0 7 8',star:'M12 2Q13 11 22 12Q13 13 12 22Q11 13 2 12Q11 11 12 2Z',pen:'m4 15 12-12q1-1 2 0l3 3q1 1 0 2L9 20l-6 1ZM14 5l5 5M5 15l4 4',eraser:'m3 13 11-11 8 8-10 11H9l-6-6q-1-1 0-2Zm5-5 8 8M10 21h11',
 bin:'M3 6h18M9 6V3h6v3M6 6l1 15h10l1-15M10 10v7m4-7v7',eye:'M2 12Q12-3 22 12Q12 27 2 12ZM15 12a3 3 0 1 1-6 0 3 3 0 1 1 6 0Z',mask:'M3 8V3h5m8 0h5v5M3 16v5h5m8 0h5v-5M7 9h10v6H7z',search:'M17 10a7 7 0 1 1-14 0 7 7 0 1 1 14 0Zm-2 5 6 6',zoom:'M17 10a7 7 0 1 1-14 0 7 7 0 1 1 14 0Zm-2 5 6 6M7 10h6m-3-3v6',minus:'M5 12h14',refresh:'M4 11a8 8 0 1 1 2 7M4 4v7h7',tick:'M21 12a9 9 0 1 1-18 0 9 9 0 1 1 18 0ZM8 12l3 3 5-6',clock:'M21 12a9 9 0 1 1-18 0 9 9 0 1 1 18 0ZM12 7v5l3 2',compare:'M3 4h7v16H3zM14 4h7v16h-7z',lock:'M5 10h14v11H5zM8 10V7a4 4 0 0 1 8 0v3M12 14v3',hand:'M8 12V5a1.5 1.5 0 0 1 3 0v5-7a1.5 1.5 0 0 1 3 0v7-5a1.5 1.5 0 0 1 3 0v6-3a1.5 1.5 0 0 1 3 0v6q0 7-7 7-4 0-7-5l-3-5q0-3 3-1l2 2Z',
};
const solidShapes = {
  book:'M5 2h15v20H5a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2Zm0 16v2h13v-2ZM9 3v9l3-2 3 2V3Z',
  home:'M3 10 12 3l9 7v10h-6v-6H9v6H3z',
  cards:'M3 8q0-2 2-2h11q2 0 2 2v10q0 2-2 2H5q-2 0-2-2zM7 10v2h7v-2zM7 14v2h4v-2zM6 3h13a2 2 0 0 1 2 2v12h-2V5H6z',
  stats:'M3 12h5v9H3zM10 3h5v18h-5zM17 8h5v13h-5z',
  settings:'M2 6h6a3.5 3.5 0 0 1 7 0h7v2h-7a3.5 3.5 0 0 1-7 0H2zM2 16h11a3.5 3.5 0 0 1 7 0h2v2h-2a3.5 3.5 0 0 1-7 0H2z',
  pause:'M6 5h4v14H6zM14 5h4v14h-4z',play:shapes.play,star:shapes.star
};
function icon(id, filled = false) {
  const solid = (filled || id === 'play' || id === 'pause') && solidShapes[id];
  const paint = solid ? 'fill="currentColor" fill-rule="evenodd"' : 'fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"';
  return '<svg class="icon" aria-hidden="true" viewBox="0 0 24 24" '+paint+'><path d="'+(solid || shapes[id])+'"/></svg>';
}
