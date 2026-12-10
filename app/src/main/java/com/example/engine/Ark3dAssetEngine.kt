package com.example.engine

/**
 * Claude-tier procedural 3D model and PBR texture generator SDK module (`@aio/3d-assets`) for AIO creations.
 * Generates procedural geometries, low-poly structures, and dynamic normal/roughness canvas textures
 * for Three.js without requiring external asset files.
 */
object Ark3dAssetEngine {

    val BUNDLED_3D_ASSETS_SDK_JS = """
window.Aio3dAssets = (function() {
  return {
    createProceduralTexture(type = 'grid', size = 512) {
      if (typeof THREE === 'undefined') return null;
      const canvas = document.createElement('canvas');
      canvas.width = size;
      canvas.height = size;
      const ctx = canvas.getContext('2d');
      if (type === 'grid') {
        ctx.fillStyle = '#1e293b';
        ctx.fillRect(0, 0, size, size);
        ctx.strokeStyle = '#38bdf8';
        ctx.lineWidth = 4;
        const step = size / 16;
        for (let x = 0; x <= size; x += step) {
          ctx.beginPath(); ctx.moveTo(x, 0); ctx.lineTo(x, size); ctx.stroke();
        }
        for (let y = 0; y <= size; y += step) {
          ctx.beginPath(); ctx.moveTo(0, y); ctx.lineTo(size, y); ctx.stroke();
        }
      } else if (type === 'noise' || type === 'roughness') {
        ctx.fillStyle = '#808080';
        ctx.fillRect(0, 0, size, size);
        const imgData = ctx.getImageData(0, 0, size, size);
        const data = imgData.data;
        for (let i = 0; i < data.length; i += 4) {
          const n = Math.floor((Math.random() - 0.5) * 60);
          data[i] = Math.min(255, Math.max(0, 128 + n));
          data[i+1] = data[i];
          data[i+2] = data[i];
        }
        ctx.putImageData(imgData, 0, 0);
      }
      const texture = new THREE.CanvasTexture(canvas);
      texture.wrapS = THREE.RepeatWrapping;
      texture.wrapT = THREE.RepeatWrapping;
      return texture;
    },
    createLowPolyTree() {
      if (typeof THREE === 'undefined') return null;
      const group = new THREE.Group();
      const trunkMat = new THREE.MeshStandardItem ? new THREE.MeshStandardMaterial({ color: 0x5c4033, roughness: 0.9 }) : null;
      const trunkGeo = new THREE.CylinderGeometry(0.2, 0.3, 1.5, 6);
      const trunk = new THREE.Mesh(trunkGeo, new THREE.MeshStandardMaterial({ color: 0x5c4033, roughness: 0.9 }));
      trunk.position.y = 0.75;
      group.add(trunk);

      const leavesGeo = new THREE.ConeGeometry(1.2, 2.5, 6);
      const leaves = new THREE.Mesh(leavesGeo, new THREE.MeshStandardMaterial({ color: 0x10b981, roughness: 0.6 }));
      leaves.position.y = 2.2;
      group.add(leaves);
      return group;
    },
    createTerrainMesh(width = 40, depth = 40, segments = 32) {
      if (typeof THREE === 'undefined') return null;
      const geometry = new THREE.PlaneGeometry(width, depth, segments, segments);
      geometry.rotateX(-Math.PI / 2);
      const pos = geometry.attributes.position;
      for (let i = 0; i < pos.count; i++) {
        const x = pos.getX(i);
        const z = pos.getZ(i);
        const y = Math.sin(x * 0.2) * Math.cos(z * 0.2) * 1.5 + Math.sin(x * 0.05) * 2.0;
        pos.setY(i, y);
      }
      geometry.computeVertexNormals();
      const material = new THREE.MeshStandardMaterial({
        color: 0x0f172a,
        roughness: 0.8,
        metalness: 0.1,
        flatShading: true
      });
      return new THREE.Mesh(geometry, material);
    }
  };
})();
    """.trimIndent()
}
